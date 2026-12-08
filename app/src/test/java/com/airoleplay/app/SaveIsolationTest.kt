package com.airoleplay.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 模板与存档互不干扰的端到端约束。
 *
 * 这里不起网络，只验本地数据层 —— 「改模板不动存档」是这个版本的核心承诺，
 * 必须在数据层就被锁住，不能只靠 UI 记得别写错地方。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class SaveIsolationTest {

    private lateinit var vm: AppViewModel

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        vm = AppViewModel(app, quiet = true)
        vm.store.update { d -> d.copy(chats = emptyList(), memories = emptyList(), saves = emptyList()) }
    }

    private fun template() = vm.store.character("c_livia")!!

    @Test
    fun startingChatCreatesSaveFromTemplate() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val chat = vm.store.chat(chatId)!!
        assertNotNull("对话必须挂在存档上", chat.saveId)
        val save = vm.store.save(chat.saveId)!!
        assertEquals("c_livia", save.ownerId)
        assertEquals("莉薇娅", save.primary!!.name)
        assertEquals(template().state, save.state)
    }

    @Test
    fun twoStartsCreateTwoIndependentSaves() {
        val a = vm.startChat("c_livia", "莉薇娅")
        val b = vm.startChat("c_livia", "莉薇娅")
        val sa = vm.store.chat(a)!!.saveId!!
        val sb = vm.store.chat(b)!!.saveId!!
        assertNotEquals("从模板开两次应该是两份存档", sa, sb)

        // 改一份的进度，另一份不动
        vm.store.updateSaveState(sa, vm.store.save(sa)!!.state.copy(m = 99))
        assertEquals(99, vm.store.save(sa)!!.state.m)
        assertNotEquals(99, vm.store.save(sb)!!.state.m)
    }

    @Test
    fun resumingSaveKeepsItsOwnProgress() {
        val first = vm.startChat("c_livia", "莉薇娅")
        val sid = vm.store.chat(first)!!.saveId!!
        vm.store.updateSaveState(sid, vm.store.save(sid)!!.state.copy(m = 88, scene = "观星台"))

        // 从模板另开一份，再回到原来那份
        vm.startChat("c_livia", "莉薇娅")
        val resumed = vm.startChat("c_livia", "莉薇娅", sid)
        val save = vm.store.save(vm.store.chat(resumed)!!.saveId)!!
        assertEquals(88, save.state.m)
        assertEquals("观星台", save.state.scene)
    }

    @Test
    fun editingTemplateDoesNotTouchSaves() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val sid = vm.store.chat(chatId)!!.saveId!!
        val before = vm.store.save(sid)!!.primary!!.supplement

        val edited = template().copy(supplement = "她其实怕水")
        val n = vm.saveCharacterScoped(edited, AppViewModel.SaveScope.TEMPLATE_ONLY)

        assertEquals("只改模板时不该动任何存档", 0, n)
        assertEquals("她其实怕水", template().supplement)
        assertEquals("存档快照必须保持原样", before, vm.store.save(sid)!!.primary!!.supplement)
    }

    @Test
    fun savingToBothUpdatesTemplateAndSaves() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val sid = vm.store.chat(chatId)!!.saveId!!

        val edited = template().copy(supplement = "她其实怕水")
        val n = vm.saveCharacterScoped(edited, AppViewModel.SaveScope.TEMPLATE_AND_SAVES)

        assertEquals(1, n)
        assertEquals("她其实怕水", template().supplement)
        assertEquals("她其实怕水", vm.store.save(sid)!!.primary!!.supplement)
    }

    @Test
    fun savingToSavesOnlyLeavesTemplateAlone() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val sid = vm.store.chat(chatId)!!.saveId!!
        val tplBefore = template().supplement

        val edited = template().copy(supplement = "只在这一局生效")
        vm.saveCharacterScoped(edited, AppViewModel.SaveScope.SAVES_ONLY)

        assertEquals("模板不该被改", tplBefore, template().supplement)
        assertEquals("只在这一局生效", vm.store.save(sid)!!.primary!!.supplement)
    }

    @Test
    fun progressNeverWritesBackToTemplate() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val sid = vm.store.chat(chatId)!!.saveId!!
        val tplState = template().state

        vm.store.updateSaveState(sid, vm.store.save(sid)!!.state.copy(m = 5, d = 5, de = 5, shame = 5, scene = "某处", thought = "内心"))

        assertEquals("模板的初始状态一个字节都不许动", tplState, template().state)
        assertEquals(5, vm.store.save(sid)!!.state.m)
    }

    @Test
    fun deletingSaveKeepsTemplate() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val sid = vm.store.chat(chatId)!!.saveId!!

        vm.deleteSave(sid)

        assertNull(vm.store.save(sid))
        assertNull("存档的对话一起走", vm.store.chat(chatId))
        assertNotNull("模板必须还在", vm.store.character("c_livia"))
    }

    @Test
    fun templateUploadCarriesNoProgress() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val sid = vm.store.chat(chatId)!!.saveId!!
        vm.store.updateSaveState(sid, vm.store.save(sid)!!.state.copy(m = 100, scene = "超市", thought = "下流"))

        // 模板本身就没被污染，所以发布出去的一定是干净的
        val payload = template().forTemplate()
        assertEquals("发布用的 state 必须是初始值", com.airoleplay.app.data.CharState(), payload.state)
        assertEquals("", payload.state.scene)
        assertEquals("", payload.state.thought)
    }

    @Test
    fun syncTemplateIntoSavePullsLatestSettings() {
        val chatId = vm.startChat("c_livia", "莉薇娅")
        val sid = vm.store.chat(chatId)!!.saveId!!
        vm.store.upsertCharacter(template().copy(supplement = "模板已改"))

        assertTrue(vm.syncTemplateIntoSave(sid))
        assertEquals("模板已改", vm.store.save(sid)!!.primary!!.supplement)
    }

    @Test
    fun newSaveTitleCountsExisting() {
        assertEquals("存档 1", vm.nextSaveTitle("c_livia"))
        vm.startChat("c_livia", "莉薇娅")
        assertEquals("存档 2", vm.nextSaveTitle("c_livia"))
    }
}
