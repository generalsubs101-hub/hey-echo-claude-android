package com.momen.heyecho;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The settings: a short main page, and one page each for what needs more words. Opening it also starts the listener. */
public class MainActivity extends Activity {
    static final int BACK = Color.rgb(26, 24, 22), CARD = Color.rgb(39, 35, 32), LINE = Color.rgb(58, 52, 48),
            TEXT = Color.rgb(245, 240, 234), DIM = Color.rgb(184, 174, 163), ACCENT = Color.rgb(240, 160, 120), INK = Color.rgb(33, 30, 27);
    private static final String[] PERMS = {Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.CAMERA};
    private static final int HOME = 0, WAKE = 1, CONTROL = 2, UNLOCK = 3, SETUP = 4, WELCOME = 5;

    private Prefs prefs;
    private Unlocker lock;
    private ScrollView scroll;
    private float dp;
    private boolean isResumed;
    private int page;
    private String shown = "", note = "";
    private long asked;

    /** One thing the phone needs, and what to do when it is missing. */
    private static final class Need {
        final String name, why, act;
        final boolean ok;
        final Runnable fix;
        Need(String name, String why, boolean ok, String act, Runnable fix) { this.name = name; this.why = why; this.ok = ok; this.act = act; this.fix = fix; }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        lock = new Unlocker(this);
        dp = getResources().getDisplayMetrics().density;
        if (getIntent().getBooleanExtra("quiet", false) && granted(PERMS[0])) {
            startListener();
            finish();
            return;
        }
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACK);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return in;
        });
        setContentView(scroll);
        page = b == null ? HOME : b.getInt("page");
        draw();
        requestPermissions(PERMS, 1);
    }

    @Override
    protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("page", page); }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        startListener();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isResumed = true;
        MascotActivity.last = false;
        if (scroll == null) return;
        startListener();
        shown = "";
        watch();
    }

    @Override
    protected void onPause() { super.onPause(); isResumed = false; if (scroll != null) scroll.removeCallbacks(watcher); }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() { if (page == HOME) super.onBackPressed(); else go(HOME); }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        startListener();
        refresh();
        if (code == 2 && !(granted(PERMS[0]) && granted(PERMS[2])) && android.os.SystemClock.uptimeMillis() - asked < 400)
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName())));
    }

    private final Runnable watcher = this::watch;

    /** Keeps the page true while it is open: the link, the eyes, Shizuku and the permissions change by themselves. */
    private void watch() {
        if (!isResumed) return;
        StringBuilder now = new StringBuilder(Internet.status).append(lock.on());
        for (Need n : needs()) now.append(n.name).append(n.ok);
        if (!now.toString().equals(shown)) { shown = now.toString(); refresh(); }
        scroll.removeCallbacks(watcher);
        scroll.postDelayed(watcher, 1000);
    }

    private boolean granted(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private void startListener() { if (prefs.wakeOn()) listen(this); }

    private static void listen(Context c) {
        if (c.checkSelfPermission(PERMS[0]) == PackageManager.PERMISSION_GRANTED) c.startForegroundService(new Intent(c, EchoService.class));
    }

    /** Off stops everything: a running call, the listener, the link for phone control and the watch over Shizuku. */
    static void turn(Context c, boolean on) {
        new Prefs(c).setWakeOn(on);
        if (on) { listen(c); return; }
        ClaudeUi ui = ClaudeUi.instance;
        // The call's own notification ends it even while Android has the accessibility service switched off.
        new Thread(() -> { if (!CallNotice.end() && ui != null && ui.inCall()) ui.endCall(); }, "HeyEchoOff").start();
        c.stopService(new Intent(c, EchoService.class));
    }

    // ---- pages

    private void go(int to) {
        page = to;
        note = "";
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(scroll.getWindowToken(), 0);
        scroll.scrollTo(0, 0);   // before drawing, which keeps the position
        draw();
    }

    /** Draws the page again, except the one that holds a phrase the user may be typing. */
    private void refresh() { if (scroll != null && page != WAKE) draw(); }

    private void say(String s) { note = s; refresh(); }

    private void draw() {
        LinearLayout l = column();
        l.setPadding(px(16), px(12), px(16), px(24));
        if (page == WAKE) wake(l);
        else if (page == CONTROL) control(l);
        else if (page == UNLOCK) unlock(l);
        else if (page == SETUP) setup(l);
        else if (page == WELCOME) welcome(l);
        else home(l);
        int y = scroll.getScrollY();
        scroll.removeAllViews();
        scroll.addView(l, new FrameLayout.LayoutParams(-1, -2));
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void home(LinearLayout l) {
        boolean on = prefs.wakeOn();
        ImageView face = icon(on ? R.drawable.ui_face_on : R.drawable.ui_face_off, 0, 168);
        face.setLayoutParams(at(px(168), px(72), 16));
        l.addView(face);
        l.addView(middle(words(on ? "Listening for" : "It doesn't listen until you turn it on", 15, DIM, false)), at(-1, -2, 14));
        l.addView(middle(words(on ? title(prefs.phrase()) : "Hey Echo is off", 32, TEXT, true)));

        LinearLayout power = card(l);
        flip(power, 0, "Hey Echo", on ? "Turns everything on or off" : "Stays off, also after a restart", on, c -> { turn(this, c); refresh(); });

        int missing = 0;
        for (Need n : needs()) if (!n.ok) missing++;
        String left = missing == 0 ? "Everything is ready" : missing == 1 ? "1 thing needs you" : missing + " things need you";
        if (missing > 0) {   // moves up while something is missing, because then nothing else matters
            LinearLayout c = card(l);
            outline(c);
            row(c, R.drawable.ui_warn, "Setup", left, R.drawable.ui_next, () -> go(SETUP));
        }

        head(l, "Calls");
        LinearLayout calls = card(l);
        row(calls, R.drawable.ui_mic, "Wake phrase", title(prefs.phrase()), R.drawable.ui_next, () -> go(WAKE));
        flip(calls, R.drawable.ui_chat, "Claude greets me first", "As soon as the call opens", prefs.greet(), prefs::setGreet);
        row(calls, R.drawable.ui_voice, "Claude's voice and speed", "In the Claude app's voice settings", R.drawable.ui_out, () -> openOrGet(ClaudeUi.CLAUDE));

        android.appwidget.AppWidgetManager strips = getSystemService(android.appwidget.AppWidgetManager.class);
        if (strips != null && strips.isRequestPinAppWidgetSupported())
            row(calls, R.drawable.ui_widget, "Home screen widget", "Talk and end with one tap", R.drawable.ui_next,
                    () -> strips.requestPinAppWidget(new android.content.ComponentName(this, StripWidget.class), null, null));

        row(calls, R.drawable.ui_face, "Mascot on the full screen", "Sleeps until you call. Tap the front camera to leave.", R.drawable.ui_next,
                () -> open(MascotActivity.open(this)));

        head(l, "Your phone");
        LinearLayout phone = card(l);
        row(phone, R.drawable.ui_phone, "Phone control", prefs.control() ? "On during calls" : "Off", R.drawable.ui_next, () -> go(CONTROL));
        row(phone, R.drawable.ui_lock, "Automatic unlock", lock.on() ? "On" : "Off", R.drawable.ui_next, () -> go(UNLOCK));
        row(phone, R.drawable.ui_home, "Welcome home", prefs.welcome() ? "On" : "Off", R.drawable.ui_next, () -> go(WELCOME));
        if (missing == 0) row(phone, R.drawable.ui_check, "Setup", left, R.drawable.ui_next, () -> go(SETUP));
    }

    private void wake(LinearLayout l) {
        top(l, "Wake phrase");
        LinearLayout type = padded(card(l));
        type.addView(words("Say this to call Claude", 14, DIM, false));
        EditText phrase = new EditText(this);
        phrase.setText(title(prefs.phrase()));
        phrase.setTextColor(TEXT);
        phrase.setTextSize(24);
        phrase.setSingleLine();
        phrase.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        phrase.setTypeface(medium());
        phrase.setContentDescription("Wake phrase");
        GradientDrawable box = shape(BACK, 18);
        box.setStroke(px(2), ACCENT);
        phrase.setBackground(box);
        phrase.setPadding(px(18), px(13), px(18), px(13));
        type.addView(phrase, at(-1, -2, 8));
        TextView why = words("Use 2 to 4 words.", 14, DIM, false);
        type.addView(why, at(-1, -2, 8));

        LinearLayout hear = padded(card(l));
        hear.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView mic = icon(R.drawable.ui_mic, ACCENT, 104);
        mic.setPadding(px(32), px(32), px(32), px(32));
        GradientDrawable round = shape(Color.rgb(14, 13, 12), 52);
        round.setStroke(px(6), ACCENT);
        mic.setBackground(new RippleDrawable(ColorStateList.valueOf(LINE), round, null));
        mic.setContentDescription("Try the phrase");
        hear.addView(mic, at(px(104), px(104), 8));
        hear.addView(middle(words("Tap, then say it", 17, TEXT, false)), at(-1, -2, 14));
        TextView heard = middle(words("Hey Echo learns how you say it.", 14, DIM, false));
        heard.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        hear.addView(heard, at(-1, -2, 4));
        press(mic, () -> {
            String bad = check(phrase);
            EchoService s = EchoService.instance;
            if (bad == null && s == null) bad = prefs.wakeOn() ? "Allow the microphone first." : "Turn Hey Echo on first.";
            if (bad != null) { heard.setText(bad); return; }
            heard.setText("Say it now...");
            s.tryPhrase(Prefs.clean(phrase.getText().toString()), ok -> runOnUiThread(() -> heard.setText(
                    ok ? "Heard you, and learned how you say it." : "Didn't hear it clearly. Try again, or pick another phrase.")));
        });

        why.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        l.addView(button("Save", 0, true, () -> {
            String bad = check(phrase);
            if (bad == null) { prefs.setPhrase(phrase.getText().toString()); changed(); }
            why.setText(bad == null ? "Saved. Say \"" + title(prefs.phrase()) + "\"." : bad);
            why.setTextColor(bad == null ? DIM : ACCENT);
        }), at(-1, -2, 14));
    }

    private void control(LinearLayout l) {
        top(l, "Phone control");
        about(l, "Let Claude use my phone", "Only during a Hey Echo call, and only while the phone is unlocked. Claude then sees your screen and can tap and type. "
                + "Banking, payment and password apps stay blocked.", prefs.control(), c -> { prefs.setControl(c); controlChanged(); refresh(); });
        about(l, "Ask me again before sending or deleting", "When this is off, Claude does what you ask at once, including sending, deleting, app permissions, "
                + "installs and accounts. A misheard request is done too. Works from your next call.", prefs.askFirst(), prefs::setAskFirst);

        boolean fresh = prefs.address().isEmpty() || prefs.token().isEmpty();
        if (fresh) {
            head(l, "New to ngrok?");
            LinearLayout n = card(l);
            outline(n);
            row(n, R.drawable.ui_out, "Get your address and token", "ngrok gives this phone its own private address, so Claude can reach it. "
                    + "Make a free account there, copy both, then add them below.", 0, null);
            pair(n, button("Get address", 0, true, () -> web("https://dashboard.ngrok.com/domains")),
                    button("Get token", 0, true, () -> web("https://dashboard.ngrok.com/get-started/your-authtoken")));
        }

        head(l, "Connection to Claude");
        LinearLayout c = card(l);
        boolean up = Internet.status.startsWith("Connected"), trying = Internet.status.startsWith("Connecting");
        String why = up ? "Claude can reach this phone" : trying ? "This takes a few seconds"
                : prefs.address().isEmpty() || prefs.token().isEmpty() ? "Add your ngrok address and token"
                : !prefs.wakeOn() ? "Hey Echo is off" : !prefs.control() ? "Turn on \"Let Claude use my phone\"" : Internet.status;
        row(c, up ? R.drawable.ui_check : R.drawable.ui_warn, up ? "Connected" : trying ? "Connecting..." : "Not connected", why, 0, null);
        act(c, "Internet address", prefs.address().isEmpty() ? "Not set" : prefs.address(), prefs.address().isEmpty() ? "Add" : "Edit", () ->
                ask("Your ngrok address", "Like name.ngrok-free.dev", prefs.address(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, t -> {
                    String host = t.toLowerCase(Locale.ROOT).replaceAll("^https?://", "").replaceAll("/.*", "");
                    if (!host.matches("[a-z0-9-]+(\\.[a-z0-9-]+)+")) return "Type the address ngrok gave you, like name.ngrok-free.dev";
                    prefs.setInternet(host, "");
                    controlChanged();
                    return null;
                }));
        act(c, "ngrok token", prefs.token().isEmpty() ? "Not set" : "Saved", prefs.token().isEmpty() ? "Add" : "Change", () ->
                ask("Your ngrok token", "Paste the token", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, t -> {
                    if (t.isEmpty()) return "Paste your ngrok token first.";
                    prefs.setInternet(prefs.address(), t);
                    controlChanged();
                    return null;
                }));
        if (!fresh) row(c, 0, "ngrok website", "Your address and token are there", R.drawable.ui_out, () -> web("https://dashboard.ngrok.com/get-started/your-authtoken"));
        act(c, "Key", "Lets Claude in. Keep it private.", "New", () -> show(new AlertDialog.Builder(this)
                .setMessage("Make a new key? The old one stops working at once.")
                .setPositiveButton("New key", (d, w) -> { prefs.newKey(); controlChanged(); say("New key made. Copy it into Claude's connector page."); })
                .setNegativeButton("Cancel", null).create()));
        pair(c, button("Copy link", R.drawable.ui_copy, false, () -> {
            if (prefs.address().isEmpty()) { say("Add your ngrok address first."); return; }
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Hey Echo link", "https://" + prefs.address() + "/mcp"));
            say("Link copied.");
        }), button("Copy key", R.drawable.ui_copy, false, () -> { copyKey(prefs.key()); say("Key copied. Paste it only into Claude's connector page."); }));
        foot(l, note.isEmpty() ? "Paste the key only into Claude's connector page." : note);
    }

    private void unlock(LinearLayout l) {
        top(l, "Automatic unlock");
        about(l, "Unlock my phone when I say my phrase", "Your phone opens for \"" + title(prefs.phrase()) + "\", then the call starts. "
                + "It stays open until your normal screen timeout.", lock.on(), c -> {
            if (c && !lock.hasPin()) { say("Add your PIN first."); return; }
            lock.setOn(c);
            say("");
        });
        LinearLayout risk = card(l);
        risk.setBackground(shape(BACK, 24));
        outline(risk);
        row(risk, R.drawable.ui_warn, "Anyone who says your phrase near your phone can open it.", null, 0, null);

        head(l, "Your phone's PIN");
        LinearLayout c = card(l);
        boolean has = lock.hasPin();
        row(c, has ? R.drawable.ui_tick : R.drawable.ui_lock, has ? "PIN saved" : "No PIN saved", has ? "Encrypted, and only on this phone" : "It is kept encrypted, only on this phone", 0, null);
        Runnable type = () -> ask("Your phone's PIN", "4 to 16 numbers", "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD, t -> {
            if (!t.matches("[0-9]{4,16}")) return "Type your PIN, 4 to 16 numbers.";
            if (!lock.save(t)) return "That didn't save. Try again.";
            note = "Saved and on. Lock your phone and say \"" + title(prefs.phrase()) + "\".";
            return null;
        });
        if (has) pair(c, button("Change PIN", 0, false, type), button("Delete PIN", 0, false, () -> { lock.forget(); say("PIN deleted."); }));
        else pair(c, button("Add PIN", 0, true, type), null);
        foot(l, (note.isEmpty() ? "" : note + "\n\n") + "Claude never gets your PIN. After one wrong PIN, automatic unlock turns itself off.");
    }

    private void welcome(LinearLayout l) {
        top(l, "Welcome home");
        about(l, "Brief me when I come home", "For a phone that always stays at home. When your other phone is back on this Wi-Fi after 15 minutes or more, this one waits "
                + "for movement in front of its camera. Then Claude welcomes you and tells you what is new.", prefs.welcome(), c -> {
            if (c && prefs.homePhone().isEmpty()) { say("Add your other phone first."); return; }
            prefs.setWelcome(c);
            welcomeChanged();
            say("");
        });

        about(l, "Also after a quiet hour", "When nobody was in front of this phone for an hour, the next one to walk up is greeted too, from 7 in the morning to 11 at night. "
                + "The front camera looks for a few seconds every 3 minutes, and stays on once the hour is over.", prefs.quiet(), c -> {
            if (c && !prefs.welcome()) { say("Turn on \"Brief me when I come home\" first."); return; }
            prefs.setQuiet(c);
            say("");
        });

        head(l, "Your other phone");
        LinearLayout c = card(l);
        act(c, "Its address on your Wi-Fi", prefs.homePhone().isEmpty() ? "Not set" : prefs.homePhone(), prefs.homePhone().isEmpty() ? "Add" : "Edit", () ->
                ask("Your other phone's address", "Like 192.168.1.20", prefs.homePhone(), InputType.TYPE_CLASS_TEXT, t -> {
                    String all = t.trim().replaceAll("[\\s,;]+", " ");
                    for (String a : all.split(" "))
                        if (!a.matches("(10|192\\.168|172\\.(1[6-9]|2\\d|3[01]))(\\.\\d{1,3}){2,3}") || a.split("\\.").length != 4)
                            return "Type the IP address from that phone's Wi-Fi settings, like 192.168.1.20";
                    prefs.setHomePhone(all);
                    prefs.setWelcome(true);
                    welcomeChanged();
                    note = "Saved and on.";
                    return null;
                }));
        row(c, 0, "Where to find it", "On that phone: Settings, Wi-Fi, the wheel beside your network, IP address. If your home has two Wi-Fi names, add the address it has on each, with a space between", 0, null);
        if (prefs.welcome()) pair(c, button("Try it now", 0, true, () -> {
            EchoService s = EchoService.instance;
            say(s != null && s.tryWelcome() ? "Step away, then walk past the front camera. A Claude call opens." : "Turn Hey Echo on first.");
        }), null);
        foot(l, (note.isEmpty() ? "" : note + "\n\n") + "After you come home the camera is on until you walk by, at most 30 minutes. Its pictures are never kept or sent. "
                + "Anyone who walks by then can start the brief, and hears it.");
    }

    /** The listener starts again as well, because Android lets it use the camera only from the moment the app is open. */
    private void welcomeChanged() {
        startListener();
        if (EchoService.instance != null) EchoService.instance.welcomeChanged();
    }

    private void setup(LinearLayout l) {
        top(l, "Setup");
        List<Need> ready = new ArrayList<>(), missing = new ArrayList<>();
        for (Need n : needs()) (n.ok ? ready : missing).add(n);
        if (!missing.isEmpty()) head(l, missing.size() == 1 ? "Needs you" : missing.size() + " things need you");
        for (Need n : missing) {
            LinearLayout c = card(l);
            outline(c);
            row(c, R.drawable.ui_warn, n.name, n.why, 0, null);
            pair(c, button(n.act, 0, true, n.fix), null);
        }
        if (ready.isEmpty()) return;
        head(l, missing.isEmpty() ? "Everything is ready" : "Ready");
        LinearLayout c = card(l);
        for (Need n : ready) row(c, R.drawable.ui_tick, n.name, n.why, 0, null);
    }

    private List<Need> needs() {
        List<Need> l = new ArrayList<>();
        l.add(new Need("Microphone", "Hears your phrase", granted(PERMS[0]), "Allow", this::permit));
        l.add(new Need("Camera", "For \"eyes up\" and welcome home", granted(PERMS[2]), "Allow", this::permit));
        l.add(new Need("Shizuku running", "Opens calls and phone control. It stops when the phone restarts.", Shell.running(), "Open Shizuku", () -> openOrGet(ClaudeUi.SHIZUKU)));
        l.add(new Need("Shizuku permission", "Lets Hey Echo use Shizuku", Shell.ready(), "Allow", Shell::askPermission));
        l.add(new Need("Notification access", "Mutes while Claude is hidden", CallNotice.ready(), "Open settings",
                () -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))));
        boolean up = ClaudeUi.instance != null, restart = !up && Shell.eyesAllowed(this) && Shell.ready();   // switched on, only not running: no need for Android's settings
        l.add(new Need(restart ? "Camera eyes are restarting" : "Accessibility", restart ? "They come back by themselves" : "Shows the ring and eyes at the camera", up,
                restart ? "Restart now" : "Open settings", () -> {
            if (restart) new Thread(() -> Shell.restartEyes(this)).start();
            else open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }));
        String assistant = String.valueOf(Settings.Secure.getString(getContentResolver(), "assistant"));
        l.add(new Need("Claude is the default assistant", "Hey Echo calls it that way", assistant.startsWith("com.anthropic."), "Open settings",
                () -> open(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))));
        return l;
    }

    /** Asks for the permissions. After two refusals Android answers no at once, without showing anything: then open the app's own settings. */
    private void permit() {
        asked = android.os.SystemClock.uptimeMillis();
        requestPermissions(PERMS, 2);
    }

    private String check(EditText phrase) {
        String why = Prefs.problem(phrase.getText().toString());
        EchoService s = EchoService.instance;
        if (why == null && s != null) {
            String w = s.unknownWord(Prefs.clean(phrase.getText().toString()));
            if (w != null) why = "The listener doesn't know \"" + w + "\". Try another word.";
        }
        return why;
    }

    private void controlChanged() { if (EchoService.instance != null) EchoService.instance.controlChanged(); }

    private void changed() { if (EchoService.instance != null) EchoService.instance.settingsChanged(); }

    private void copyKey(String key) {
        ClipData c = ClipData.newPlainText("Hey Echo key", key);
        android.os.PersistableBundle hide = new android.os.PersistableBundle();
        hide.putBoolean("android.content.extra.IS_SENSITIVE", true);   // Android shows dots instead of the key
        c.getDescription().setExtras(hide);
        getSystemService(ClipboardManager.class).setPrimaryClip(c);
    }

    /** Opens an app, or its Play Store page if the phone does not have it yet. */
    private void openOrGet(String app) {
        Intent i = getPackageManager().getLaunchIntentForPackage(app);
        open(i != null ? i : new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + app)));
    }

    private void open(Intent i) {
        try { if (i != null) startActivity(i); } catch (android.content.ActivityNotFoundException ignored) { }
    }

    private void web(String link) { open(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link))); }

    /** One text to type. The answer says what is wrong with it, or null once it is saved. */
    private void ask(String title, String hint, String value, int type, java.util.function.Function<String, String> save) {
        EditText e = new EditText(this);
        e.setInputType(type);
        e.setHint(hint);
        e.setText(value);
        e.setContentDescription(title);
        e.setSaveEnabled(false);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        FrameLayout f = new FrameLayout(this);
        f.setPadding(px(20), px(8), px(20), 0);
        f.addView(e);
        AlertDialog d = new AlertDialog.Builder(this).setTitle(title).setView(f).setPositiveButton("Save", null).setNegativeButton("Cancel", null).create();
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        show(d);
        e.requestFocus();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String bad = save.apply(e.getText().toString().trim());
            if (bad != null) { e.setError(bad); return; }
            d.dismiss();
            refresh();
        });
    }

    /** Shows a dialog in this app's colours. */
    private void show(AlertDialog d) {
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(shape(LINE, 24), px(20)));
        d.show();
        for (int b : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE}) {
            d.getButton(b).setTextColor(ACCENT);
            d.getButton(b).setAllCaps(false);
        }
    }

    // ---- pieces

    static String title(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.split(" ")) if (!w.isEmpty()) b.append(b.length() == 0 ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams at(int w, int h, int above) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = px(above);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        return p;
    }

    private GradientDrawable shape(int color, int corner) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(corner));
        return g;
    }

    private LinearLayout card(LinearLayout l) {
        LinearLayout c = column();
        c.setBackground(shape(CARD, 24));
        c.setClipToOutline(true);
        l.addView(c, at(-1, -2, 14));
        return c;
    }

    private LinearLayout padded(LinearLayout c) { c.setPadding(px(20), px(20), px(20), px(20)); return c; }

    private void outline(LinearLayout c) { ((GradientDrawable) c.getBackground()).setStroke(px(1.5f), ACCENT); }

    private static Typeface medium() { return Typeface.create("sans-serif-medium", Typeface.NORMAL); }

    private TextView words(String s, int size, int color, boolean strong) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (strong) t.setTypeface(medium());
        return t;
    }

    private static TextView middle(TextView t) { t.setGravity(Gravity.CENTER_HORIZONTAL); return t; }

    private ImageView icon(int res, int tint, int size) {
        ImageView i = new ImageView(this);
        i.setImageResource(res);
        if (tint != 0) i.setImageTintList(ColorStateList.valueOf(tint));
        i.setLayoutParams(new LinearLayout.LayoutParams(px(size), px(size)));
        return i;
    }

    private static void press(View v, Runnable r) { v.setOnClickListener(x -> r.run()); }

    private RippleDrawable ripple(GradientDrawable under, int corner) { return new RippleDrawable(ColorStateList.valueOf(0x33F5F0EA), under, shape(Color.WHITE, corner)); }

    private void head(LinearLayout l, String s) {
        TextView t = words(s, 14, ACCENT, true);
        t.setAccessibilityHeading(true);
        t.setPadding(px(18), px(8), px(18), 0);
        l.addView(t, at(-1, -2, 14));
    }

    private void foot(LinearLayout l, String s) {
        TextView t = words(s, 14, DIM, false);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        t.setPadding(px(18), 0, px(18), 0);
        l.addView(t, at(-1, -2, 14));
    }

    private void top(LinearLayout l, String s) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = icon(R.drawable.ui_back, TEXT, 48);
        back.setPadding(px(12), px(12), px(12), px(12));
        back.setBackground(ripple(null, 24));
        back.setContentDescription("Back");
        press(back, () -> go(HOME));
        bar.addView(back);
        TextView t = words(s, 24, TEXT, true);
        t.setAccessibilityHeading(true);
        t.setPadding(px(4), 0, 0, 0);
        bar.addView(t);
        LinearLayout.LayoutParams p = at(-1, -2, 4);
        p.leftMargin = px(-8);
        l.addView(bar, p);
    }

    /** A line in a card: icon, two texts, and what stands at its end. Lines after the first get a hairline above. */
    private LinearLayout line(LinearLayout card, int icon, String a, String b) {
        if (card.getChildCount() > 0) {
            View rule = new View(this);
            rule.setBackgroundColor(LINE);
            card.addView(rule, new LinearLayout.LayoutParams(-1, Math.max(1, px(1))));
        }
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(68));
        r.setPadding(px(18), px(10), px(18), px(10));
        if (icon != 0) r.addView(icon(icon, ACCENT, 22));
        LinearLayout t = column();
        t.addView(words(a, 16, TEXT, false));
        if (b != null) t.addView(words(b, 14, DIM, false));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.leftMargin = icon != 0 ? px(16) : 0;
        p.rightMargin = px(12);
        r.addView(t, p);
        card.addView(r, new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    private void row(LinearLayout card, int icon, String a, String b, int end, Runnable tap) {
        LinearLayout r = line(card, icon, a, b);
        if (end != 0) r.addView(icon(end, DIM, 20));
        if (tap == null) return;
        r.setBackground(ripple(null, 0));
        press(r, tap);
    }

    private void act(LinearLayout card, String a, String b, String does, Runnable tap) {
        LinearLayout r = line(card, 0, a, b);
        TextView t = words(does, 15, ACCENT, true);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(px(64));
        t.setMinHeight(px(48));
        t.setContentDescription(does + " " + a);
        t.setBackground(ripple(null, 24));
        press(t, tap);
        r.setPadding(px(18), px(10), px(8), px(10));
        r.addView(t);
    }

    private void flip(LinearLayout card, int icon, String a, String b, boolean on, Consumer<Boolean> set) {
        LinearLayout r = line(card, icon, a, b);
        Toggle t = toggle(a, on, set);
        r.addView(t);
        r.setOnClickListener(v -> t.toggle());
        r.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private Toggle toggle(String a, boolean on, Consumer<Boolean> set) {
        Toggle t = new Toggle(this, a);
        t.setChecked(on);
        t.setOnCheckedChangeListener((v, c) -> set.accept(c));
        return t;
    }

    /** A card of its own for a switch that needs explaining. */
    private void about(LinearLayout l, String a, String b, boolean on, Consumer<Boolean> set) {
        LinearLayout c = card(l), r = new LinearLayout(this);
        c.setPadding(px(18), px(10), px(18), px(18));
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = words(a, 17, TEXT, false);
        t.setPadding(0, 0, px(12), 0);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(toggle(a, on, set));
        c.addView(r);
        c.addView(words(b, 14, DIM, false), at(-1, -2, 6));
    }

    private View button(String s, int icon, boolean main, Runnable tap) {
        LinearLayout b = new LinearLayout(this);
        b.setGravity(Gravity.CENTER);
        b.setMinimumHeight(px(48));
        b.setPadding(px(14), px(8), px(14), px(8));
        b.setBackground(ripple(shape(main ? ACCENT : LINE, 24), 24));
        if (icon != 0) b.addView(icon(icon, main ? INK : TEXT, 18));
        TextView t = words(s, 15, main ? INK : TEXT, true);
        if (icon != 0) t.setPadding(px(8), 0, 0, 0);
        b.addView(t);
        b.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(v, i);
                i.setClassName("android.widget.Button");
            }
        });
        press(b, tap);
        return b;
    }

    /** One or two buttons side by side at the end of a card. */
    private void pair(LinearLayout card, View a, View b) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(px(18), px(4), px(18), px(18));
        r.addView(a, new LinearLayout.LayoutParams(0, -2, 1));
        if (b != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.leftMargin = px(10);
            r.addView(b, p);
        }
        card.addView(r);
    }

    private int px(float d) { return Math.round(d * dp); }
}
