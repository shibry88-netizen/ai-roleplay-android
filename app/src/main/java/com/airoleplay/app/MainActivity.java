package com.airoleplay.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

/**
 * WebView 壳：加载 assets/index.html，把单文件 HTML 原样封装为 Android App。
 * HTML 自身实现全部业务功能（人物/群聊/世界/编辑/持久化/记忆等），本类只提供运行时能力：
 * 文件选择、返回键桥接、深色状态栏、外部链接处理。
 */
public class MainActivity extends Activity {

    private WebView web;
    private ValueCallback<Uri[]> filePathCallback;
    private static final int FILE_CHOOSER_REQUEST = 1001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        web = new WebView(this);
        setContentView(web);

        // 深色背景，避免加载瞬间白闪
        web.setBackgroundColor(Color.parseColor("#0B0B0C"));
        View decor = getWindow().getDecorView();
        decor.setBackgroundColor(Color.parseColor("#0B0B0C"));

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);                    // HTML 全部逻辑依赖 JS
        s.setDomStorageEnabled(true);                     // localStorage 持久化
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setAllowFileAccessFromFileURLs(true);           // file:// 下加载 assets 资源
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW); // API 拉取（https 配置）
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);                       // 尊重 viewport meta
        s.setMediaPlaybackRequiresUserGesture(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                Uri uri = req.getUrl();
                String scheme = uri.getScheme();
                // 外部链接用系统浏览器打开，不劫持页面内导航
                if (scheme != null && (scheme.equals("http") || scheme.equals("https"))) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                        return true;
                    } catch (Exception ignored) { }
                }
                return false;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            // HTML 中 <input type="file"> 的图片/附件选择
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
                                             FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = cb;
                try {
                    Intent intent = params.createIntent();
                    startActivityForResult(Intent.createChooser(intent, "选择文件"), FILE_CHOOSER_REQUEST);
                } catch (Exception e) {
                    if (filePathCallback != null) {
                        filePathCallback.onReceiveValue(null);
                        filePathCallback = null;
                    }
                    Toast.makeText(MainActivity.this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
                }
                return true;
            }

            @Override
            public boolean onConsoleMessage(ConsoleMessage cm) {
                // 保留控制台日志便于排查，不输出敏感信息
                return super.onConsoleMessage(cm);
            }
        });

        // 加载本地 HTML（所有功能内置）
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != FILE_CHOOSER_REQUEST || filePathCallback == null) return;
        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                int n = data.getClipData().getItemCount();
                results = new Uri[n];
                for (int i = 0; i < n; i++) results[i] = data.getClipData().getItemAt(i).getUri();
            } else if (data.getData() != null) {
                results = new Uri[]{data.getData()};
            }
        }
        filePathCallback.onReceiveValue(results);
        filePathCallback = null;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode != KeyEvent.KEYCODE_BACK) return super.onKeyDown(keyCode, event);

        // 页面导航由 HTML 的 stack[] 栈管理：栈深度>1 时回退一屏，否则退出 App。
        // 用 evaluateJavascript 读取栈顶，保证与页面 back() 动画走同一套逻辑。
        web.evaluateJavascript(
            "(function(){ try {"
                + "if (typeof stack !== 'undefined' && stack.length > 1) { back(); return 'back'; }"
                + "return 'exit';"
                + "} catch(e) { return 'exit'; } })()",
            value -> {
                if (value != null && value.contains("exit")) finish();
            });
        return true;
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
