package ca.robotameri.ghost;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

public class GhostKeys extends InputMethodService {

    private KeysView view;
    final Dict dict = new Dict();
    private volatile boolean dictReady;
    private final StringBuilder word = new StringBuilder();
    private String prevWord;
    private EditorInfo ei;
    private boolean raw, suggest, noLearn, noCorrect;
    private String lastOrig, lastFix;
    private boolean justCorrected;
    private long lastSpaceAt;
    private SharedPreferences prefs;

    @SuppressWarnings("deprecation")
    private SharedPreferences shared() {
        return getSharedPreferences("ghost", Context.MODE_MULTI_PROCESS);
    }
    JSONObject cfg = new JSONObject();
    final List<String> clips = new ArrayList<>();
    private ClipboardManager cm;
    private ClipboardManager.OnPrimaryClipChangedListener clipL;
    private SpeechRecognizer sr;
    boolean listening;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final HandlerThread worker = new HandlerThread("ghost-keys");
    private Handler wk;
    private static final Object SUG = new Object(), SAVE = new Object();
    private int gen;
    private String cacheWord, cacheFix;
    private final Runnable saveLearned = () -> {
        if (prefs != null && dictReady) prefs.edit().putString("learned", dict.dumpLearned()).apply();
    };

    private void onWorker(Runnable r) {
        if (wk != null) wk.post(r);
    }

    private void learnLater(String w, String prev) {
        if (noLearn || w == null || w.isEmpty()) return;
        onWorker(() -> {
            if (dictReady) dict.learn(w, prev);
        });
        scheduleSave();
    }

    private void scheduleSave() {
        if (wk == null) return;
        wk.removeCallbacksAndMessages(SAVE);
        wk.postAtTime(saveLearned, SAVE, SystemClock.uptimeMillis() + 5000);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("ghostkeys", 0);
        if (!prefs.contains("learned")) {
            String old = shared().getString("learned", null);
            if (old != null) prefs.edit().putString("learned", old).apply();
        }
        if (!prefs.contains("clips")) {
            String old = shared().getString("clips", null);
            if (old != null) prefs.edit().putString("clips", old).apply();
        }
        loadCfg();
        worker.start();
        wk = new Handler(worker.getLooper());
        wk.post(() -> {
            try (InputStream a = getAssets().open("dict/en.txt"); InputStream b = getAssets().open("dict/es.txt")) {
                dict.load(a, b);
                dict.loadLearned(prefs.getString("learned", null));
            } catch (Exception ignored) {
            }
            dictReady = true;
        });
        try {
            JSONArray a = new JSONArray(prefs.getString("clips", "[]"));
            for (int i = 0; i < a.length(); i++) clips.add(a.getString(i));
        } catch (Exception ignored) {
        }
        cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipL = this::onClip;
        if (cm != null) cm.addPrimaryClipChangedListener(clipL);
    }

    @Override
    public void onDestroy() {
        if (cm != null && clipL != null) cm.removePrimaryClipChangedListener(clipL);
        stopVoice();
        if (wk != null) {
            wk.removeCallbacksAndMessages(SAVE);
            wk.post(saveLearned);
        }
        worker.quitSafely();
        super.onDestroy();
    }

    private void onClip() {
        if (!cfg.optBoolean("clip", true) || cm == null) return;
        try {
            ClipData d = cm.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return;
            ClipDescription desc = d.getDescription();
            if (desc != null && desc.getExtras() != null && desc.getExtras().getBoolean("android.content.extra.IS_SENSITIVE"))
                return;
            CharSequence t = d.getItemAt(0).coerceToText(this);
            if (t == null) return;
            String s = t.toString();
            if (s.trim().isEmpty() || s.length() > 4000) return;
            clips.remove(s);
            clips.add(0, s);
            while (clips.size() > 20) clips.remove(clips.size() - 1);
            saveClips();
        } catch (Exception ignored) {
        }
    }

    private void saveClips() {
        JSONArray a = new JSONArray();
        for (String c : clips) a.put(c);
        prefs.edit().putString("clips", a.toString()).apply();
    }

    void clearClips() {
        clips.clear();
        saveClips();
        view.closePanel();
        view.flash("clipboard cleared");
    }

    private void loadCfg() {
        try {
            cfg = new JSONObject(shared().getString("keys", "{}"));
        } catch (Exception e) {
            cfg = new JSONObject();
        }
        long f = cfg.optLong("forget", 0);
        if (prefs != null && f > prefs.getLong("forgotAt", 0)) {
            prefs.edit().putLong("forgotAt", f).remove("learned").apply();
            onWorker(() -> {
                if (dictReady) dict.clearLearned();
            });
        }
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public View onCreateInputView() {
        view = new KeysView(this);
        return view;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        ei = info;
        loadCfg();
        int cls = info.inputType & InputType.TYPE_MASK_CLASS;
        int var = info.inputType & InputType.TYPE_MASK_VARIATION;
        raw = cls == InputType.TYPE_NULL;
        boolean text = cls == InputType.TYPE_CLASS_TEXT;
        boolean pass = text && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                || (cls == InputType.TYPE_CLASS_NUMBER && var == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        boolean addr = text && (var == InputType.TYPE_TEXT_VARIATION_URI || var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || var == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS);
        suggest = text && !pass && cfg.optBoolean("predict", true);
        noLearn = !suggest || (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0;
        noCorrect = !suggest || addr || (info.inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0 || !cfg.optBoolean("autocorrect", true);
        word.setLength(0);
        prevWord = null;
        justCorrected = false;
        cacheWord = null;
        cacheFix = null;
        boolean numeric = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME;
        if (view == null) return;
        view.start(numeric ? "sym" : "abc");
        autoShift();
        updateStrip();
    }

    @Override
    public void onFinishInputView(boolean finishing) {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null && word.length() > 0) ic.finishComposingText();
        word.setLength(0);
        stopVoice();
        super.onFinishInputView(finishing);
    }

    @Override
    public void onUpdateSelection(int oldSelStart, int oldSelEnd, int newSelStart, int newSelEnd, int candStart, int candEnd) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candStart, candEnd);
        if (word.length() > 0 && (candStart < 0 || newSelStart != newSelEnd || newSelEnd != candEnd)) {
            word.setLength(0);
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.finishComposingText();
            updateStrip();
        }
        if (word.length() == 0) autoShift();
    }

    String enterLabel() {
        if (ei == null) return "⏎";
        if ((ei.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0) return "⏎";
        switch (ei.imeOptions & EditorInfo.IME_MASK_ACTION) {
            case EditorInfo.IME_ACTION_GO:
                return "go";
            case EditorInfo.IME_ACTION_SEARCH:
                return "find";
            case EditorInfo.IME_ACTION_SEND:
                return "send";
            case EditorInfo.IME_ACTION_NEXT:
                return "next";
            case EditorInfo.IME_ACTION_DONE:
                return "done";
            default:
                return "⏎";
        }
    }

    private boolean isSep(String s) {
        return s.length() == 1 && " .,!?;:)\"\n".indexOf(s.charAt(0)) >= 0;
    }

    void onText(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || s.isEmpty()) return;
        if (view.ctrl || view.alt) {
            sendMeta(s);
            return;
        }
        char c = s.charAt(0);
        boolean snipStart = c == ';' && word.length() == 0 && suggest;
        boolean letter = s.length() == 1 && (Character.isLetter(c) || (c == '\'' && word.length() > 0) || snipStart
                || (word.length() > 0 && word.charAt(0) == ';' && Character.isLetterOrDigit(c)));
        if (suggest && letter) {
            justCorrected = false;
            word.append(s);
            ic.setComposingText(word, 1);
            updateStrip();
        } else if (suggest && isSep(s)) {
            if (s.equals(" ") && word.length() == 0 && SystemClock.uptimeMillis() - lastSpaceAt < 450) {
                CharSequence b = ic.getTextBeforeCursor(2, 0);
                if (b != null && b.length() == 2 && b.charAt(1) == ' ' && Character.isLetterOrDigit(b.charAt(0))) {
                    ic.deleteSurroundingText(1, 0);
                    ic.commitText(". ", 1);
                    lastSpaceAt = 0;
                    prevWord = null;
                    justCorrected = false;
                    autoShift();
                    updateStrip();
                    return;
                }
            }
            commitWord(true, s);
            if (s.equals(" ")) lastSpaceAt = SystemClock.uptimeMillis();
        } else {
            flushWord();
            justCorrected = false;
            ic.commitText(s, 1);
            updateStrip();
        }
        autoShift();
    }

    private String snippet(String trig) {
        switch (trig) {
            case ";date":
                return new SimpleDateFormat("dd.MM.yyyy", Locale.US).format(new Date());
            case ";time":
                return new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
            case ";shrug":
                return "¯\\_(ツ)_/¯";
            case ";now":
                try {
                    return new JSONObject(shared().getString("wall", "{}")).optString("now", "");
                } catch (Exception e) {
                    return "";
                }
            default:
                JSONObject sn = cfg.optJSONObject("snips");
                return sn == null ? null : sn.optString(trig, null);
        }
    }

    private void commitWord(boolean correct, String sep) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        String w = word.toString();
        String out = w;
        justCorrected = false;
        if (!w.isEmpty()) {
            if (w.startsWith(";")) {
                String exp = snippet(w.toLowerCase(Locale.ROOT));
                if (exp != null && !exp.isEmpty()) out = exp;
            } else {
                if (correct && !noCorrect) {
                    String fx = dictReady ? dict.quickFix(w) : null;
                    if (fx == null && w.equals(cacheWord)) fx = cacheFix;
                    if (fx != null && !fx.equals(w)) {
                        out = fx;
                        lastOrig = w;
                        lastFix = fx;
                        justCorrected = sep.equals(" ");
                    }
                }
                learnLater(out, prevWord);
                prevWord = out;
            }
        }
        word.setLength(0);
        cacheWord = null;
        cacheFix = null;
        ic.commitText(out + sep, 1);
        if (!sep.equals(" ") && !sep.isEmpty()) prevWord = null;
        updateStrip();
    }

    private void flushWord() {
        if (word.length() == 0) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.finishComposingText();
        if (word.charAt(0) != ';') learnLater(word.toString(), prevWord);
        prevWord = word.toString();
        word.setLength(0);
        cacheWord = null;
    }

    void onDelete() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (justCorrected && lastFix != null && lastOrig != null) {
            CharSequence before = ic.getTextBeforeCursor(lastFix.length() + 1, 0);
            if (before != null && before.toString().equals(lastFix + " ")) {
                ic.deleteSurroundingText(lastFix.length() + 1, 0);
                ic.commitText(lastOrig, 1);
                final String kept = lastOrig;
                onWorker(() -> {
                    if (dictReady) dict.keep(kept);
                });
                scheduleSave();
                justCorrected = false;
                view.flash("kept “" + lastOrig + "”");
                lastFix = null;
                autoShift();
                return;
            }
        }
        justCorrected = false;
        if (word.length() > 0) {
            word.setLength(word.length() - 1);
            if (word.length() == 0) ic.commitText("", 1);
            else ic.setComposingText(word, 1);
            updateStrip();
        } else {
            CharSequence sel = ic.getSelectedText(0);
            if (sel != null && sel.length() > 0) ic.commitText("", 1);
            else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }
        autoShift();
    }

    void deleteWord() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (word.length() > 0) {
            word.setLength(0);
            ic.commitText("", 1);
            updateStrip();
            return;
        }
        CharSequence b = ic.getTextBeforeCursor(64, 0);
        if (b == null || b.length() == 0) return;
        int i = b.length();
        while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
        while (i > 0 && !Character.isWhitespace(b.charAt(i - 1))) i--;
        ic.deleteSurroundingText(b.length() - i, 0);
        autoShift();
    }

    void onEnter() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (word.length() > 0) commitWord(true, "");
        prevWord = null;
        if (raw) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        } else {
            int action = ei == null ? EditorInfo.IME_ACTION_NONE : ei.imeOptions & EditorInfo.IME_MASK_ACTION;
            boolean multi = ei != null && (ei.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
            boolean noAction = ei != null && (ei.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
            if (!multi && !noAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED)
                ic.performEditorAction(action);
            else ic.commitText("\n", 1);
        }
        autoShift();
        updateStrip();
    }

    void pick(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || s == null) return;
        final String w = s;
        ic.commitText(w + " ", 1);
        learnLater(w, prevWord);
        if (!noLearn && word.length() > 0 && w.equalsIgnoreCase(word.toString())) onWorker(() -> {
            if (dictReady) dict.keep(w);
        });
        prevWord = w;
        word.setLength(0);
        cacheWord = null;
        justCorrected = false;
        lastSpaceAt = 0;
        autoShift();
        updateStrip();
    }

    private void key(int code, int meta) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        long t = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta));
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta));
    }

    private int mods() {
        int m = 0;
        if (view.ctrl) m |= KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        if (view.alt) m |= KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
        if (view.select) m |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        return m;
    }

    private void sendMeta(String s) {
        char c = Character.toLowerCase(s.charAt(0));
        int code = -1;
        if (c >= 'a' && c <= 'z') code = KeyEvent.KEYCODE_A + (c - 'a');
        else if (c >= '0' && c <= '9') code = KeyEvent.KEYCODE_0 + (c - '0');
        else if (c == ' ') code = KeyEvent.KEYCODE_SPACE;
        else if (c == '[') code = KeyEvent.KEYCODE_LEFT_BRACKET;
        else if (c == ']') code = KeyEvent.KEYCODE_RIGHT_BRACKET;
        else if (c == '\\') code = KeyEvent.KEYCODE_BACKSLASH;
        else if (c == '.') code = KeyEvent.KEYCODE_PERIOD;
        else if (c == ',') code = KeyEvent.KEYCODE_COMMA;
        else if (c == '/') code = KeyEvent.KEYCODE_SLASH;
        else if (c == '-') code = KeyEvent.KEYCODE_MINUS;
        flushWord();
        if (code < 0) {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.commitText(s, 1);
        } else {
            key(code, mods() & ~(KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON));
        }
        view.clearMods();
    }

    void moveCursor(int steps) {
        flushWord();
        updateStrip();
        int code = steps < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        for (int i = 0; i < Math.abs(steps); i++) key(code, view.select ? KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON : 0);
    }

    void action(String a) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        flushWord();
        switch (a) {
            case "esc":
                key(KeyEvent.KEYCODE_ESCAPE, mods());
                break;
            case "tab":
                key(KeyEvent.KEYCODE_TAB, mods());
                break;
            case "left":
                key(KeyEvent.KEYCODE_DPAD_LEFT, mods());
                break;
            case "right":
                key(KeyEvent.KEYCODE_DPAD_RIGHT, mods());
                break;
            case "up":
                key(KeyEvent.KEYCODE_DPAD_UP, mods());
                break;
            case "down":
                key(KeyEvent.KEYCODE_DPAD_DOWN, mods());
                break;
            case "home":
                key(KeyEvent.KEYCODE_MOVE_HOME, mods());
                break;
            case "end":
                key(KeyEvent.KEYCODE_MOVE_END, mods());
                break;
            case "all":
                ic.performContextMenuAction(android.R.id.selectAll);
                break;
            case "copy":
                ic.performContextMenuAction(android.R.id.copy);
                view.flash("copied");
                break;
            case "cut":
                ic.performContextMenuAction(android.R.id.cut);
                break;
            case "paste":
                ic.performContextMenuAction(android.R.id.paste);
                break;
            case "undo":
                key(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON);
                break;
            case "redo":
                key(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON | KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON);
                break;
            default:
                break;
        }
        if (!a.equals("left") && !a.equals("right") && !a.equals("up") && !a.equals("down")) view.clearMods();
        updateStrip();
    }

    void tool(String t) {
        switch (t) {
            case "nav":
                view.setPage(view.page.equals("nav") ? "abc" : "nav");
                break;
            case "clip": {
                List<String> items = new ArrayList<>(clips);
                view.openPanel("clip", items);
                break;
            }
            case "snip": {
                List<String> items = new ArrayList<>();
                for (String b : new String[]{";date", ";time", ";now", ";shrug"}) items.add(b);
                JSONObject sn = cfg.optJSONObject("snips");
                if (sn != null) {
                    Iterator<String> it = sn.keys();
                    while (it.hasNext()) items.add(it.next());
                }
                view.openPanel("snip", items);
                break;
            }
            case "jot":
                jot();
                break;
            case "mic":
                voice();
                break;
            case "hide":
                requestHideSelf(0);
                break;
            default:
                break;
        }
    }

    String snipPreview(String trig) {
        String s = snippet(trig);
        return s == null ? "" : s;
    }

    void panelPick(String kind, String item) {
        InputConnection ic = getCurrentInputConnection();
        view.closePanel();
        if (ic == null) return;
        flushWord();
        if (kind.equals("clip")) ic.commitText(item, 1);
        else {
            String s = snippet(item);
            if (s != null) ic.commitText(s, 1);
        }
        updateStrip();
    }

    private void jot() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        flushWord();
        CharSequence sel = ic.getSelectedText(0);
        String text;
        if (sel != null && sel.length() > 0) text = sel.toString();
        else {
            CharSequence b = ic.getTextBeforeCursor(1000, 0);
            String s = b == null ? "" : b.toString();
            int nl = s.lastIndexOf('\n');
            text = nl >= 0 ? s.substring(nl + 1) : s;
        }
        text = text.trim().replace('\n', ' ');
        if (text.isEmpty()) {
            view.flash("nothing to jot");
            return;
        }
        Date d = new Date();
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d);
        String line = "▓. " + new SimpleDateFormat("HH:mm:ss", Locale.US).format(d) + " // " + text + "\n";
        String p = Docs.write("jots/" + day + ".md", line, true);
        view.flash(p.isEmpty() ? "jot failed" : "jotted ▓");
    }

    String voiceLang() {
        long mine = prefs.getLong("voiceAt", 0), rack = cfg.optLong("voiceAt", 0);
        if (mine > rack) return prefs.getString("voice", "en-US");
        return cfg.optString("voice", "en-US");
    }

    void toggleVoiceLang() {
        String v = voiceLang().startsWith("en") ? "es-MX" : "en-US";
        prefs.edit().putString("voice", v).putLong("voiceAt", System.currentTimeMillis()).apply();
        view.flash("voice · " + v);
    }

    private void voice() {
        if (listening) {
            stopVoice();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            view.flash("grant mic in ghost: rack → keys");
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            view.flash("no speech service on this phone");
            return;
        }
        flushWord();
        boolean onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
        sr = onDevice ? SpeechRecognizer.createOnDeviceSpeechRecognizer(this) : SpeechRecognizer.createSpeechRecognizer(this);
        sr.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle params) {
            }

            @Override
            public void onBeginningOfSpeech() {
            }

            @Override
            public void onRmsChanged(float rms) {
                if (view != null) view.setLevel(rms);
            }

            @Override
            public void onBufferReceived(byte[] buffer) {
            }

            @Override
            public void onEndOfSpeech() {
            }

            @Override
            public void onError(int error) {
                String m = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "heard nothing" : "voice error " + error;
                stopVoice();
                if (view != null) view.flash(m);
            }

            @Override
            public void onResults(Bundle results) {
                ArrayList<String> r = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                stopVoice();
                InputConnection ic = getCurrentInputConnection();
                if (ic != null && r != null && !r.isEmpty() && !r.get(0).isEmpty()) {
                    ic.commitText(r.get(0) + " ", 1);
                    prevWord = null;
                }
                autoShift();
            }

            @Override
            public void onPartialResults(Bundle partial) {
                ArrayList<String> r = partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (view != null && r != null && !r.isEmpty()) view.setVoice(r.get(0));
            }

            @Override
            public void onEvent(int eventType, Bundle params) {
            }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLang());
        listening = true;
        view.setVoice("");
        try {
            sr.startListening(i);
        } catch (Exception e) {
            stopVoice();
            view.flash("voice unavailable");
        }
    }

    void stopVoice() {
        listening = false;
        if (sr != null) {
            try {
                sr.cancel();
                sr.destroy();
            } catch (Exception ignored) {
            }
            sr = null;
        }
        if (view != null) {
            view.setLevel(0);
            updateStrip();
        }
    }

    private void autoShift() {
        if (view == null) return;
        InputConnection ic = getCurrentInputConnection();
        boolean on = false;
        if (ic != null && ei != null && suggest && word.length() == 0) {
            on = ic.getCursorCapsMode(ei.inputType) != 0;
        }
        view.setAutoShift(on);
    }

    void updateStrip() {
        if (view == null || listening) return;
        if (!suggest) {
            view.showTools();
            return;
        }
        final String w = word.toString();
        final String prev = prevWord;
        final int my = ++gen;
        if (w.startsWith(";")) {
            String s = snippet(w.toLowerCase(Locale.ROOT));
            view.showSugs(new String[]{"", s == null ? "" : s.length() > 24 ? s.substring(0, 24) + "…" : s, ""}, null);
            return;
        }
        if (w.isEmpty() && prev == null) {
            view.showTools();
            return;
        }
        if (w.isEmpty()) view.showTools();
        if (wk == null) return;
        final boolean correct = !noCorrect;
        wk.removeCallbacksAndMessages(SUG);
        wk.postAtTime(() -> {
            if (!dictReady) return;
            final String[] labels = new String[3], values = new String[3];
            String fix = null;
            boolean tools = false;
            if (!w.isEmpty()) {
                List<Dict.Sug> s = dict.suggest(w, prev, 4);
                String best = null, second = null;
                for (Dict.Sug g : s) {
                    String c = Dict.caseLike(w, g.word);
                    if (c.equals(w)) continue;
                    if (best == null) best = c;
                    else if (second == null) second = c;
                }
                fix = correct ? dict.autocorrect(w, prev) : null;
                if (fix != null && !fix.equals(w)) {
                    if (!fix.equals(best)) second = best;
                    labels[0] = "“" + w + "”";
                    values[0] = w;
                    labels[1] = fix;
                    values[1] = fix;
                    labels[2] = second == null ? "" : second;
                    values[2] = second;
                } else {
                    fix = null;
                    labels[0] = best == null ? "" : best;
                    values[0] = best;
                    labels[1] = w;
                    values[1] = w;
                    labels[2] = second == null ? "" : second;
                    values[2] = second;
                }
            } else {
                List<String> nx = dict.next(prev, 3);
                if (nx.isEmpty()) tools = true;
                else {
                    String[] a = new String[3];
                    for (int i = 0; i < 3; i++) a[i] = i < nx.size() ? nx.get(i) : "";
                    labels[0] = a[1];
                    labels[1] = a[0];
                    labels[2] = a[2];
                    System.arraycopy(labels, 0, values, 0, 3);
                }
            }
            final String fx = fix;
            final boolean showTools = tools;
            ui.post(() -> {
                if (my != gen || view == null || listening) return;
                if (!word.toString().equals(w)) return;
                if (!w.isEmpty()) {
                    cacheWord = w;
                    cacheFix = fx;
                }
                if (showTools) view.showTools();
                else view.showSugs(labels, values);
            });
        }, SUG, SystemClock.uptimeMillis() + 30);
    }

    boolean haptic() {
        return cfg.optBoolean("haptic", true);
    }

    boolean numRow() {
        return cfg.optBoolean("numrow", false);
    }

    float scale() {
        return (float) cfg.optDouble("scale", 1.0);
    }

    String wall() {
        return shared().getString("wall", null);
    }
}
