package ca.robotameri.ghost;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

public class WordsActivity extends Activity {
    private WebView web;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(0xff0c110b);
        web.getSettings().setJavaScriptEnabled(true);
        web.addJavascriptInterface(new Api(), "words");
        web.loadUrl("file:///android_asset/www/words.html");
        setContentView(web);
    }

    @Override
    protected void onPause() {
        web.evaluateJavascript("window.flush&&flush()", null);
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.evaluateJavascript("window.load&&load()", null);
    }

    private static final class Api {
        @JavascriptInterface
        public String read() {
            return Docs.read("words.md");
        }

        @JavascriptInterface
        public boolean write(String text) {
            String path = Docs.write("words.md", text, false);
            return path != null && !path.isEmpty();
        }
    }
}
