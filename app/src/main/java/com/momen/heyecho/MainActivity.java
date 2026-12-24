package com.momen.heyecho;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** The settings screen. Opening it also starts the listener. */
public class MainActivity extends Activity {
    private static final int TEXT = Color.rgb(240, 236, 230), DIM = Color.rgb(168, 160, 150),
            CARD = Color.rgb(50, 47, 45), ACCENT = Color.rgb(217, 119, 87);
    private static final String[] PERMS = {Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.CAMERA};
    private Prefs prefs;
    private LinearLayout checks;
    private TextView link;
    private Switch autoUnlock;
    private float dp;
    private boolean isResumed;
    private String shown = Internet.status;
    private boolean eyesShown;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        dp = getResources().getDisplayMetrics().density;
        if (getIntent().getBooleanExtra("quiet", false) && granted(PERMS[0])) {
            startListener();
            finish();
            return;
        }
        build();
        requestPermissions(PERMS, 1);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        startListener();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isResumed = true;
        if (checks == null) return;
        startListener();
        autoUnlock.setChecked(new Unlocker(this).on());
        showChecks();
        showLink();
    }

    /** Keeps the link's state current while this screen is open. */
    private void showLink() {
        if (!isResumed) return;
        if (!Internet.status.equals(shown)) { shown = Internet.status; link.setText(shown); }
        if (eyesShown != (ClaudeUi.instance != null)) showChecks();
        link.postDelayed(this::showLink, 1000);
    }

    @Override
    protected void onPause() { super.onPause(); isResumed = false; }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        startListener();
        showChecks();
    }

    private boolean granted(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private void startListener() {
        if (granted(PERMS[0]) && prefs.wakeOn()) startForegroundService(new Intent(this, EchoService.class));
    }

    /** Off stops everything: a running call, the listener, the link for phone control and the watch over Shizuku. */
    private void turn(boolean on) {
        prefs.setWakeOn(on);
        if (on) { startListener(); return; }
        ClaudeUi ui = ClaudeUi.instance;
        // The call's own notification ends it even while Android has the accessibility service switched off.
        new Thread(() -> { if (!CallNotice.end() && ui != null && ui.inCall()) ui.endCall(); }, "HeyEchoOff").start();
        stopService(new Intent(this, EchoService.class));
    }

    private void build() {
        LinearLayout page = column();
        page.setPadding(px(20), px(20), px(20), px(32));
        page.addView(label("Hey Echo", 28, TEXT));

        LinearLayout power = card(page, "On / off");
        Switch on = toggle();
        on.setTextSize(18);
        on.setTextColor(TEXT);
        on.setMinHeight(px(56));
        on.setChecked(prefs.wakeOn());
        TextView state = label("", 14, DIM);
        Runnable say = () -> {
            on.setText(prefs.wakeOn() ? "Hey Echo is on" : "Hey Echo is off");
            state.setText(prefs.wakeOn() ? "Listening for \"" + prefs.phrase() + "\"."
                    : "It doesn't listen, and Claude can't reach this phone. It stays off after a restart, until you turn it on here.");
        };
        say.run();
        on.setOnCheckedChangeListener((v, c) -> { turn(c); say.run(); });
        power.addView(on);
        power.addView(state);

        checks = card(page, "Setup");

        LinearLayout wake = card(page, "Wake word");
        EditText phrase = new EditText(this);
        phrase.setText(prefs.phrase());
        phrase.setTextColor(TEXT);
        phrase.setSingleLine();
        phrase.setContentDescription("Wake phrase");
        phrase.setBackgroundTintList(ColorStateList.valueOf(ACCENT));
        wake.addView(phrase);
        TextView note = label("2 to 4 words.", 14, DIM);
        LinearLayout row = new LinearLayout(this);
        row.addView(button("Try it", v -> {
            String why = check(phrase);
            EchoService s = EchoService.instance;
            if (why == null && s == null) why = prefs.wakeOn() ? "Allow the microphone first." : "Turn Hey Echo on first.";
            if (why != null) { note.setText(why); return; }
            note.setText("Say it now...");
            s.tryPhrase(Prefs.clean(phrase.getText().toString()), ok -> runOnUiThread(() -> note.setText(
                    ok ? "Heard you, and learned how you say it." : "Didn't hear it clearly. Try again, or pick another phrase.")));
        }));
        row.addView(button("Save", v -> {
            String why = check(phrase);
            if (why == null) { prefs.setPhrase(phrase.getText().toString()); changed(); say.run(); }
            note.setText(why == null ? "Saved. Say \"" + prefs.phrase() + "\"." : why);
        }));
        wake.addView(row);
        wake.addView(note);

        LinearLayout greet = card(page, "Greeting");
        Switch hello = toggle();
        hello.setText("Claude greets me first");
        hello.setTextSize(16);
        hello.setTextColor(TEXT);
        hello.setMinHeight(px(48));
        hello.setChecked(prefs.greet());
        hello.setOnCheckedChangeListener((v, c) -> prefs.setGreet(c));
        greet.addView(hello);
        greet.addView(label("The phone asks Claude for it silently when the call opens.", 14, DIM));

        LinearLayout control = card(page, "Phone control");
        Switch hands = toggle();
        hands.setText("Let Claude use my phone");
        hands.setTextSize(16);
        hands.setTextColor(TEXT);
        hands.setMinHeight(px(48));
        hands.setChecked(prefs.control());
        hands.setOnCheckedChangeListener((v, c) -> { prefs.setControl(c); controlChanged(); });
        control.addView(hands);
        control.addView(label("Only during a Hey Echo call, and only with the phone unlocked (see below). Claude then sees your screen and can tap and type. "
                + "It cannot use banking, payment or password apps.", 14, DIM));
        Switch ask = toggle();
        ask.setText("Ask me again before sending or deleting");
        ask.setTextSize(16);
        ask.setTextColor(TEXT);
        ask.setMinHeight(px(48));
        ask.setChecked(prefs.askFirst());
        ask.setOnCheckedChangeListener((v, c) -> prefs.setAskFirst(c));
        control.addView(ask);
        control.addView(label("Off: what you ask for is done at once, including sending, deleting, app permissions, installs and accounts, so a misheard request is done too. Turn it on to be asked first. Works from your next call.", 14, DIM));
        TextView copied = label("The key is what lets Claude in. Paste it only into Claude's connector page.", 14, DIM);
        LinearLayout keys = new LinearLayout(this);
        keys.addView(button("Copy key", v -> { copyKey(prefs.key()); copied.setText("Copied. Paste it only into Claude's connector page."); }));
        keys.addView(button("New key", v -> new android.app.AlertDialog.Builder(this).setMessage("Make a new key? The old one stops working at once.")
                .setPositiveButton("New key", (d, w) -> { prefs.newKey(); controlChanged(); copied.setText("New key made. Copy it into Claude's connector page."); })
                .setNegativeButton("Cancel", null).show()));
        control.addView(keys);
        control.addView(copied);

        control.addView(label("Internet link", 16, TEXT));
        EditText address = field("Your ngrok address", prefs.address(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText token = field(prefs.token().isEmpty() ? "Your ngrok token" : "Token saved. Paste a new one to change it", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        control.addView(address);
        control.addView(token);
        link = label(Internet.status, 14, DIM);
        control.addView(button("Connect", v -> {
            String host = address.getText().toString().trim().toLowerCase(java.util.Locale.ROOT).replaceAll("^https?://", "").replaceAll("/.*", "");
            if (!host.matches("[a-z0-9-]+(\\.[a-z0-9-]+)+")) { link.setText("Type the address ngrok gave you, like name.ngrok-free.dev"); return; }
            String t = token.getText().toString().trim();
            if (t.isEmpty() && prefs.token().isEmpty()) { link.setText("Paste your ngrok token first."); return; }
            prefs.setInternet(host, t);
            token.setText("");
            controlChanged();
            link.setText(prefs.control() ? "Connecting..." : "Saved. Turn on \"Let Claude use my phone\" to connect.");
        }));
        control.addView(button("Copy link for Claude", v -> {
            if (prefs.address().isEmpty()) { link.setText("Add your ngrok address first."); return; }
            getSystemService(android.content.ClipboardManager.class).setPrimaryClip(
                    android.content.ClipData.newPlainText("Hey Echo link", "https://" + prefs.address() + "/mcp"));
            link.setText("Link copied.");
        }));
        control.addView(link);

        Unlocker lock = new Unlocker(this);
        LinearLayout open = card(page, "Automatic unlock");
        autoUnlock = toggle();
        autoUnlock.setText("Unlock my phone when I say my phrase");
        autoUnlock.setTextSize(16);
        autoUnlock.setTextColor(TEXT);
        autoUnlock.setMinHeight(px(48));
        autoUnlock.setChecked(lock.on());
        open.addView(autoUnlock);
        open.addView(label("Anyone who says your phrase near your phone can then open it. It stays open until your normal screen timeout.", 14, DIM));
        EditText pin = field(lock.hasPin() ? "PIN saved. Type a new one to change it" : "Your phone's PIN", "",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        open.addView(pin);
        TextView told = label("The PIN is encrypted and stays on this phone. Claude never gets it. After one wrong PIN this switches itself off.", 14, DIM);
        LinearLayout pins = new LinearLayout(this);
        pins.addView(button("Save PIN", v -> {
            String t = pin.getText().toString();
            if (!t.matches("[0-9]{4,16}")) { told.setText("Type your PIN, 4 to 16 numbers."); return; }
            boolean ok = lock.save(t);
            pin.setText("");
            if (ok) pin.setHint("PIN saved. Type a new one to change it");
            autoUnlock.setChecked(lock.on());
            told.setText(ok ? "Saved and on. Lock your phone and say \"" + prefs.phrase() + "\"." : "That didn't save. Try again.");
        }));
        pins.addView(button("Delete PIN", v -> {
            lock.forget();
            pin.setText("");
            pin.setHint("Your phone's PIN");
            autoUnlock.setChecked(false);
            told.setText("PIN deleted.");
        }));
        autoUnlock.setOnCheckedChangeListener((v, c) -> {
            if (c && !lock.hasPin()) { autoUnlock.setChecked(false); told.setText("Type your PIN and press Save PIN first."); }
            else lock.setOn(c);
        });
        open.addView(pins);
        open.addView(told);

        LinearLayout call = card(page, "Claude's call voice and speed");
        call.addView(label("These live in the Claude app's own voice settings.", 14, DIM));
        call.addView(button("Open Claude", v -> openOrGet(ClaudeUi.CLAUDE)));

        ScrollView s = new ScrollView(this);
        s.addView(page);
        s.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            v.setPadding(0, i.top, 0, i.bottom);
            return in;
        });
        setContentView(s);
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

    private void copyKey(String key) {
        android.content.ClipData c = android.content.ClipData.newPlainText("Hey Echo key", key);
        android.os.PersistableBundle hide = new android.os.PersistableBundle();
        hide.putBoolean("android.content.extra.IS_SENSITIVE", true);   // Android shows dots instead of the key
        c.getDescription().setExtras(hide);
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(c);
    }

    private void changed() { if (EchoService.instance != null) EchoService.instance.settingsChanged(); }

    /** One line per thing the phone still needs; tapping a missing one opens the right place. */
    private void showChecks() {
        eyesShown = ClaudeUi.instance != null;
        while (checks.getChildCount() > 1) checks.removeViewAt(1);
        check("Microphone", granted(PERMS[0]), () -> requestPermissions(PERMS, 1));
        check("Camera, for \"eyes up\"", granted(PERMS[2]), () -> requestPermissions(PERMS, 1));
        check("Shizuku running", Shell.running(), () -> openOrGet(ClaudeUi.SHIZUKU));
        check("Shizuku allowed", Shell.ready(), Shell::askPermission);
        check("Notification access, to mute with Claude hidden", CallNotice.ready(),
                () -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        boolean allowed = Shell.eyesAllowed(this) && Shell.ready();   // switched on, only not running: no need for Android's settings
        check(allowed && !eyesShown ? "Camera eyes are restarting" : "Accessibility, for the camera eyes", eyesShown, () -> {
            if (allowed) new Thread(() -> Shell.restartEyes(this)).start();
            else open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        });
        String assistant = String.valueOf(Settings.Secure.getString(getContentResolver(), "assistant"));
        check("Claude is the default assistant", assistant.startsWith("com.anthropic."),
                () -> open(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)));
    }

    private void check(String what, boolean ok, Runnable fix) {
        TextView t = label((ok ? "\u2713  " : "\u2022  ") + what + (ok ? "" : "  -  tap to fix"), 16, ok ? DIM : ACCENT);
        t.setMinHeight(px(44));
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        if (!ok) t.setOnClickListener(v -> fix.run());
        checks.addView(t);
    }

    /** Opens an app, or its Play Store page if the phone does not have it yet. */
    private void openOrGet(String app) {
        Intent i = getPackageManager().getLaunchIntentForPackage(app);
        open(i != null ? i : new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + app)));
    }

    private void open(Intent i) {
        try { if (i != null) startActivity(i); } catch (android.content.ActivityNotFoundException ignored) { }
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout card(LinearLayout page, String title) {
        LinearLayout l = column();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(px(18));
        l.setBackground(bg);
        l.setPadding(px(18), px(16), px(18), px(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(14);
        page.addView(l, lp);
        l.addView(label(title, 18, TEXT));
        return l;
    }

    private TextView label(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, px(3), 0, px(3));
        return t;
    }

    private EditText field(String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setInputType(type);
        e.setHint(hint);
        e.setHintTextColor(DIM);
        e.setText(value);
        e.setTextColor(TEXT);
        e.setTextSize(16);
        e.setSaveEnabled(false);
        e.setBackgroundTintList(ColorStateList.valueOf(ACCENT));
        return e;
    }

    /** A switch in this app's own colours: some phones (Samsung) otherwise draw it nearly black on the dark card. */
    private Switch toggle() {
        Switch s = new Switch(this);
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{ACCENT, Color.rgb(185, 180, 174)}));
        s.setTrackTintList(new ColorStateList(states, new int[]{Color.rgb(122, 74, 56), Color.rgb(96, 91, 87)}));
        s.setTrackTintMode(android.graphics.PorterDuff.Mode.SRC_IN);
        return s;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(ACCENT);
        b.setBackgroundTintList(ColorStateList.valueOf(Color.rgb(66, 61, 58)));
        b.setOnClickListener(l);
        return b;
    }

    private int px(int d) { return Math.round(d * dp); }
}
