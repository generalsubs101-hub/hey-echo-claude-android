package com.momen.heyecho;

import android.accessibilityservice.GestureDescription;
import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.Locale;
import java.util.regex.Pattern;

import static android.accessibilityservice.AccessibilityService.*;

/** The tools Claude can use on this phone during a Hey Echo call. Every rule about what is allowed lives here. */
final class Hands {
    /** Why something was not done; the text goes back to Claude. */
    static final class No extends Exception { No(String why) { super(why); } }

    /** Money, passwords, sign-in codes and government ID, by package or app name. */
    private static final Pattern PRIVATE_APP = Pattern.compile("(?i)bank|wallet|samsungpass|spay|paypal|payoneer|revolut|"
            + "\\bwise\\b|transferwise|venmo|zain ?cash|orange ?money|cliq|efawateer|binance|coinbase|crypto|metamask|kraken|trading|"
            + "etoro|authenticator|authy|password|1password|onepassword|agilebits|bitwarden|lastpass|keepass|dashlane|nordpass|"
            + "protonpass|proton\\.android\\.pass|credentialmanager|traderise|axi\\.pelican|okex|okx|pointcheckout|taptapsend|ofss\\.fcdb|com\\.valu\\.|modee\\.sanad|moi\\.ministry|بنك|محفظة");
    /** Screens where only the user may decide, always: Claude's own approvals, this app's keys, fingerprints. */
    private static final Pattern USER_ONLY = Pattern.compile("com\\.anthropic\\..*|com\\.momen\\.heyecho|moe\\.shizuku\\..*|com\\.samsung\\.android\\.biometrics.*");
    /** Permission pop-ups and installs: the user's too, unless they turned off "Ask me again". */
    private static final Pattern USER_FIRST = Pattern.compile(".*permissioncontroller|.*packageinstaller");
    /** Buttons that act on the outside world or cannot be undone. */
    private static final String RISKY_WORDS = "send|post|publish|share|tweet|submit|apply|buy|purchase|order|checkout|check out|pay|"
            + "subscribe|donate|transfer|book|reserve|delete|remove|erase|clear all|discard|uninstall|install|reset|format|"
            + "sign out|log ?out|unfriend|block|report|accept|agree|allow|call|dial|invite|connect|confirm|"
            + "إرسال|نشر|مشاركة|شراء|دفع|حذف|إزالة|اتصال|تأكيد|قبول|موافق";
    private static final Pattern RISKY = Pattern.compile("(?i)(?<![\\p{L}])(" + RISKY_WORDS + ")(?![\\p{L}])");
    /** The same acts in a sentence ("sends the message", "deleting it"), for what Claude says a tap does. */
    private static final Pattern RISKY_ACT = Pattern.compile("(?i)\\b(send|post|publish|shar(e|ing)|tweet|submit|apply|applies|buy|purchas|order|"
            + "check(s|ing)? ?out|pay|subscrib|donat|transfer|book(s|ing)?\\b|reserv|delet|remov|eras|clear|discard|uninstall|install|reset|format|"
            + "(sign|log)(s|ing)? ?out|unfriend|block|report|accept|agree|allow|call|dial|invit|connect|confirm)|"
            + "إرسال|نشر|مشاركة|شراء|دفع|حذف|إزالة|اتصال|تأكيد|قبول|موافق");
    /** "opens the post" only looks at something; the button's own label is still checked. */
    private static final Pattern ONLY_OPENS = Pattern.compile("(?i)^\\s*(opens?|opening|shows?|selects?|goes|go|closes?|types?|searches|search)\\b(?!.*(\\band\\b|\\bthen\\b|[,;&])).*");
    /** In Settings, whatever protects the phone against theft or takeover is always left to the user. */
    private static final Pattern PROTECTION = Pattern.compile("(?i)debug|developer|oem|accessib|unknown apps|unknown sources|auto blocker|device admin|"
            + "lock screen|screen lock|biometric|fingerprint|face recognition|password|passkey|\\bpin\\b|security|play protect|find my|special access|encrypt|factory|reset");
    /** Left to the user too, unless they turned off "Ask me again". */
    private static final Pattern PROTECTION_FIRST = Pattern.compile("(?i)privacy|permission|default apps|vpn|backup|account");

    private static final Pattern SECRET_FIELD = Pattern.compile(
            "(?i)password|passcode|\\bpin\\b|\\bcvv\\b|\\bcvc\\b|card number|security code|one.?time|\\botp\\b|verification code|iban");
    private static final Pattern SEARCH_FIELD = Pattern.compile("(?i)search|find|url|address bar|web address|بحث");

    private static final int MAX_ELEMENTS = 180, MAX_TEXT = 12000;
    private static List<AccessibilityNodeInfo> seen = new ArrayList<>();   // what the numbers in the last look stand for

    private final ClaudeUi ui;

    private Hands(ClaudeUi ui) { this.ui = ui; }

    // ------------------------------------------------------------ the tools

    static boolean askFirst() {
        ClaudeUi ui = ClaudeUi.instance;
        return ui == null || new Prefs(ui).askFirst();
    }

    static JSONArray tools() throws JSONException {
        boolean ask = askFirst();
        String yes = "\"user_said_yes\":{\"type\":\"boolean\",\"description\":\"" + (ask ? "True only if the user has just said yes, out loud, to this exact action."
                : "True if the user asked for this out loud during this call. Their request is enough; do not ask again.") + "\"}";
        return new JSONArray()
                .put(tool("look_at_screen", "See the phone's screen as the user sees it now: a picture, plus numbered buttons, fields and text. "
                        + "Call it at once, before saying anything, whenever the user points at something with words: look, see, this, that, these, here, there, it, "
                        + "or asks what something is, says or means and has not named it. They mean what is on this screen. Never ask what they are pointing at, and never say you cannot see it, before looking. "
                        + "Look again each time they point, because the screen may have changed. Set picture to false only when the text alone is enough.",
                        true, "\"picture\":{\"type\":\"boolean\"}"))
                .put(tool("tap", "Tap something: give its number from the last look, or x and y from 0 to 1000 (left to right, top to bottom) when it has no number.",
                        false, "\"element\":{\"type\":\"integer\"},\"x\":{\"type\":\"number\"},\"y\":{\"type\":\"number\"},\"hold\":{\"type\":\"boolean\",\"description\":\"Long press\"},"
                                + "\"purpose\":{\"type\":\"string\",\"description\":\"What this tap does, honestly, e.g. 'opens search' or 'sends the message'\"}," + yes, "purpose"))
                .put(tool("type_text", "Type into a text field. Replaces what is there unless add is true. Does not send anything.",
                        false, "\"text\":{\"type\":\"string\"},\"element\":{\"type\":\"integer\",\"description\":\"The field's number; leave out to use the one already selected\"},\"add\":{\"type\":\"boolean\"}", "text"))
                .put(tool("scroll", "Show more of the page. down = further down the page.",
                        false, "\"direction\":{\"type\":\"string\",\"enum\":[\"down\",\"up\",\"left\",\"right\"]}", "direction"))
                .put(tool("press_key", "Press a phone key.",
                        false, "\"key\":{\"type\":\"string\",\"enum\":[\"back\",\"home\",\"recents\",\"notifications\",\"quick_settings\",\"enter\",\"play_pause\",\"next_track\",\"previous_track\"]}," + yes, "key"))
                .put(tool("open_app", "Open an installed app on this phone by its name. \"Open Chrome\" and the like always mean this phone: do it at once, never ask whether phone or laptop. If it is not installed, open its website with open_link.",
                        false, "\"name\":{\"type\":\"string\"}", "name"))
                .put(tool("open_link", "Open a web address on this phone. During a phone call links open here, never ask whether phone or laptop.",
                        false, "\"url\":{\"type\":\"string\",\"description\":\"Starts with https:// or http://\"}", "url"))
                .put(tool("use_camera", "See what is in front of the user through the phone's back camera. When the user says \"eyes up\", first ask only: Photo or video? "
                        + "Call this only after they answered, or if they already said which. The phone shows the camera for about 2 seconds so the user can aim, then closes it. "
                        + "video is 6 pictures, one a second, without sound. Then say what you see, or answer what they asked about it.",
                        true, "\"kind\":{\"type\":\"string\",\"enum\":[\"photo\",\"video\"],\"description\":\"What the user chose\"}", "kind"))
                .put(tool("start_code_session", "Start a new Claude Code session that works on the user's laptop, with a task in the user's own words. "
                        + (ask ? "First call it with only the task: nothing happens yet, and you learn which computer and folder it is for. "
                        + "Read the task, computer and folder to the user, wait for a spoken yes, then call it again with the same task and user_said_yes. "
                        : "When the user asked for it, call it once with user_said_yes true, without asking again. ")
                        + "It is sent when this call ends, so the call goes on. Never say it is already running.",
                        false, "\"task\":{\"type\":\"string\",\"description\":\"What the laptop should do, as the user said it\"}," + yes, "task"))
                .put(tool("change_setting", "Change a phone setting directly, without opening Settings. value is on or off, or 0 to 100 for brightness and volumes.",
                        false, "\"setting\":{\"type\":\"string\",\"enum\":[\"location\",\"wifi\",\"mobile_data\",\"bluetooth\",\"airplane_mode\",\"flashlight\",\"do_not_disturb\","
                                + "\"dark_mode\",\"auto_rotate\",\"battery_saver\",\"brightness\",\"media_volume\",\"ring_volume\",\"alarm_volume\",\"call_volume\"]},\"value\":{\"type\":\"string\"}," + yes, "setting", "value"));
    }

    /** These change what is on the phone's screen or a setting, but cannot delete, overwrite or send. Tapping, typing, keys and laptop tasks can. */
    private static final Set<String> HARMLESS = new HashSet<>(java.util.Arrays.asList("open_app", "open_link", "scroll", "change_setting"));

    private static JSONObject tool(String name, String what, boolean readOnly, String props, String... required) throws JSONException {
        return new JSONObject().put("name", name).put("description", what)
                .put("inputSchema", new JSONObject("{\"type\":\"object\",\"properties\":{" + props + "}}").put("required", new JSONArray(required)))
                .put("annotations", new JSONObject().put("readOnlyHint", readOnly).put("destructiveHint", !readOnly && !HARMLESS.contains(name)).put("openWorldHint", true));
    }

    /** Runs one tool and returns MCP content. One at a time, so taps never overlap. */
    /** What Claude does on this phone right now, or "", and how much it did so far. For the mascot, which works along. */
    static volatile String doing = "";
    static volatile int jobs;

    static JSONArray run(String name, JSONObject a) throws No, JSONException {
        doing = name.matches("[a-z_]+") ? name : "";
        try {
            JSONArray done = work(name, a);
            jobs++;
            return done;
        } finally { doing = ""; }
    }

    private static synchronized JSONArray work(String name, JSONObject a) throws No, JSONException {
        ClaudeUi ui = ClaudeUi.instance;
        if (ui == null) throw new No("Hey Echo's accessibility access is off. Ask the user to turn it on in the Hey Echo app.");
        if (!ui.inCall()) throw new No("Phone control only works during a Hey Echo call. The user starts one by saying the wake phrase.");
        if (ui.getSystemService(KeyguardManager.class).isKeyguardLocked()
                || !ui.getSystemService(PowerManager.class).isInteractive()) {
            EchoService s = EchoService.instance;
            if (s == null || !s.openPhone()) throw new No("The phone is locked. Ask the user to unlock it.");
        }
        if (MascotActivity.visible) MascotActivity.aside = true;   // whatever opens now covers the mascot; it returns after the call
        Hands h = new Hands(ui);
        Log.i(ClaudeUi.TAG, "hands: " + name);
        boolean yes = a.optBoolean("user_said_yes", false);
        switch (name) {
            case "look_at_screen": return h.lookNow(a.optBoolean("picture", true));
            case "tap": return h.tap(a, yes);
            case "type_text": return h.type(a);
            case "scroll": return h.scroll(a.optString("direction"));
            case "press_key": return h.key(a.optString("key"), yes);
            case "open_app": return h.openApp(a.optString("name"));
            case "use_camera": return h.camera(a.optString("kind"));
            case "start_code_session": return h.codeSession(a.optString("task").trim(), yes);
            case "open_link": return h.openLink(a.optString("url"));
            case "change_setting": return text(h.setting(a.optString("setting"), a.optString("value").trim().toLowerCase(Locale.ROOT), yes));
            default: throw new No("No such tool: " + name);
        }
    }

    // ------------------------------------------------------------ what is allowed

    static boolean privateApp(String pkg, String label) {
        return PRIVATE_APP.matcher(pkg).find() || PRIVATE_APP.matcher(label).find();
    }

    private static boolean userOnly(String pkg) {
        return USER_ONLY.matcher(pkg).matches() || (askFirst() && USER_FIRST.matcher(pkg).matches());
    }

    private String label(String pkg) {
        try {
            PackageManager pm = ui.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) { return pkg; }
    }

    /** The windows Claude may see and touch. Refuses if anything private is showing, or if it cannot tell. */
    private List<AccessibilityNodeInfo> windows() throws No {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        int half = size().height() / 2;
        for (AccessibilityWindowInfo w : ui.getWindows()) {
            Rect r = new Rect();
            w.getBoundsInScreen(r);
            boolean app = w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION;
            if (!app && !(w.getType() == AccessibilityWindowInfo.TYPE_SYSTEM && r.height() > half)) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null || root.getPackageName() == null) {
                if (w.isActive()) throw new No("This screen cannot be read, so it is off limits. Try again in a moment, or press home.");
                continue;
            }
            String pkg = root.getPackageName().toString(), name = label(pkg);
            if (userOnly(pkg))
                throw new No("\"" + name + "\" is showing. Only the user may use that screen. Ask them to do it, or press home.");
            if (privateApp(pkg, name))
                throw new No("\"" + name + "\" is a banking, payment or password app, so it is off limits. The user has to do this part. Press home to leave it.");
            out.add(root);
        }
        if (out.isEmpty()) throw new No("Nothing readable is on the screen. Try again in a moment.");
        return out;
    }

    /** True for a button that sends, buys, deletes or the like. Long texts are list items, so only how they begin counts. */
    static boolean risky(String label) {
        String s = label.trim();
        java.util.regex.Matcher m = RISKY.matcher(s);
        return s.length() <= 40 ? m.find() : m.lookingAt();
    }

    private static void needYes(boolean yes, String what) throws No {
        if (!yes && !askFirst()) throw new No("Not done yet: " + what + ". If the user asked for this during this call, call this again now with user_said_yes true, without asking them. If they did not, ask first.");
        if (!yes) throw new No("Not done yet: " + what + ". Tell the user exactly what will happen, wait for a spoken yes, then call this again with user_said_yes true.");
    }

    // ------------------------------------------------------------ eyes

    /** The user is pointing at the screen, so nothing was just pressed and there is nothing to wait for. */
    private JSONArray lookNow(boolean picture) throws No, JSONException {
        long start = SystemClock.uptimeMillis();
        JSONArray out = see("", picture);
        Log.i(ClaudeUi.TAG, "looked at the screen in " + (SystemClock.uptimeMillis() - start) + " ms");
        return out;
    }

    private JSONArray look(String done, boolean picture) throws No, JSONException {
        settle();
        return see(done, picture);
    }

    private JSONArray see(String done, boolean picture) throws No, JSONException {
        List<AccessibilityNodeInfo> roots = windows();
        StringBuilder b = new StringBuilder(done);
        List<AccessibilityNodeInfo> list = new ArrayList<>();
        b.append("On screen: ").append(label(roots.get(0).getPackageName().toString())).append('\n');
        for (AccessibilityNodeInfo r : roots) describe(r, false, list, b, 0);
        seen = list;
        if (list.size() >= MAX_ELEMENTS || b.length() >= MAX_TEXT) b.append("(more is not listed)\n");
        JSONArray out = text(b.toString());
        if (picture) {
            Bitmap shot = ui.grab();
            windows();   // still nothing private, now that the picture is taken
            if (shot == null) out.put(new JSONObject().put("type", "text").put("text", "Android does not allow a picture of this screen."));
            else out.put(new JSONObject().put("type", "image").put("mimeType", "image/jpeg").put("data", jpeg(shot)));
        }
        return out;
    }

    private void describe(AccessibilityNodeInfo n, boolean labelled, List<AccessibilityNodeInfo> list, StringBuilder b, int depth) {
        if (n == null || depth > 60 || list.size() >= MAX_ELEMENTS || b.length() >= MAX_TEXT || !n.isVisibleToUser()) return;
        boolean acts = acts(n);
        String own = own(n);
        if (acts || (!labelled && !own.isEmpty())) {
            String name = own.isEmpty() && acts ? name(n) : own;
            list.add(n);
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            Rect s = size();
            b.append(list.size()).append(' ').append(kind(n)).append(" \"").append(name).append('"');
            if (n.isCheckable()) b.append(n.isChecked() ? " on" : " off");
            if (n.isSelected()) b.append(" selected");
            if (n.isFocused() && n.isEditable()) b.append(" typing here");
            if (!n.isEnabled()) b.append(" disabled");
            b.append(" @").append(1000 * r.centerX() / s.width()).append(',').append(1000 * r.centerY() / s.height()).append('\n');
            labelled = labelled || acts;
        }
        for (int i = 0; i < n.getChildCount(); i++) describe(n.getChild(i), labelled, list, b, depth + 1);
    }

    private static boolean acts(AccessibilityNodeInfo n) { return n.isClickable() || n.isEditable() || n.isCheckable(); }

    private static String kind(AccessibilityNodeInfo n) {
        return n.isEditable() ? "field" : n.isCheckable() ? "switch" : n.isClickable() ? "button" : "text";
    }

    private static String own(AccessibilityNodeInfo n) {
        if (n.isPassword()) return "(password, hidden)";
        CharSequence t = n.getText() != null && n.getText().length() > 0 ? n.getText() : n.getContentDescription();
        if ((t == null || t.length() == 0) && n.isEditable()) t = n.getHintText();
        return t == null ? "" : cut(t.toString().trim().replaceAll("\\s+", " "), n.isClickable() ? 200 : 500);
    }

    /** The words inside a button that has none of its own. */
    private static String inside(AccessibilityNodeInfo n) {
        StringBuilder b = new StringBuilder();
        gather(n, b, 0);
        return cut(b.toString().trim(), 200);
    }

    private static void gather(AccessibilityNodeInfo n, StringBuilder b, int depth) {
        for (int i = 0; i < n.getChildCount() && b.length() < 200 && depth < 12; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null || acts(c)) continue;
            String s = own(c);
            if (!s.isEmpty()) b.append(s).append(". ");
            gather(c, b, depth + 1);
        }
    }

    private static String cut(String s, int max) { return s.length() <= max ? s : s.substring(0, max) + "..."; }

    /** Waits until the screen stops changing, 3 s at most. */
    private void settle() {
        long start = SystemClock.uptimeMillis();
        EchoService.sleep(350);
        while (SystemClock.uptimeMillis() - ui.lastChange() < 350 && SystemClock.uptimeMillis() - start < 3000) EchoService.sleep(80);
    }

    private Rect size() { return ui.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds(); }

    private static String jpeg(Bitmap full) {
        int w = 540;
        Bitmap small = Bitmap.createScaledBitmap(full, w, full.getHeight() * w / full.getWidth(), true);
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, 55, os);
        return Base64.encodeToString(os.toByteArray(), Base64.NO_WRAP);
    }

    static JSONArray text(String s) throws JSONException {
        return new JSONArray().put(new JSONObject().put("type", "text").put("text", s));
    }

    // ------------------------------------------------------------ hands

    private AccessibilityNodeInfo element(int number) throws No {
        AccessibilityNodeInfo n = number >= 1 && number <= seen.size() ? seen.get(number - 1) : null;
        if (n == null) throw new No("There is no element " + number + ". Look at the screen again.");
        String before = name(n);
        if (!n.refresh() || !n.isVisibleToUser() || !before.equals(name(n)))
            throw new No("The screen has changed since the last look. Look again and use the new numbers.");
        return n;
    }

    private static String name(AccessibilityNodeInfo n) {
        String s = own(n);
        if (s.isEmpty()) s = inside(n);
        return s.isEmpty() && n.getViewIdResourceName() != null
                ? n.getViewIdResourceName().replaceAll(".*/", "").replace('_', ' ') : s;
    }

    private JSONArray tap(JSONObject a, boolean yes) throws No, JSONException {
        List<AccessibilityNodeInfo> roots = windows();
        AccessibilityNodeInfo n;
        float x, y;
        Rect r = new Rect(), s = size();
        if (a.has("element")) {
            n = element(a.getInt("element"));
            n.getBoundsInScreen(r);
            x = r.exactCenterX();
            y = r.exactCenterY();
        } else {
            double fx = a.optDouble("x", -1), fy = a.optDouble("y", -1);
            if (!(fx >= 0 && fx <= 1000 && fy >= 0 && fy <= 1000)) throw new No("Give an element number, or x and y from 0 to 1000.");
            x = (float) Math.min(s.width() - 1, fx * s.width() / 1000);
            y = (float) Math.min(s.height() - 1, fy * s.height() / 1000);
            n = under(roots, (int) x, (int) y);
        }
        String name = n == null ? "" : name(n), purpose = a.optString("purpose");
        if (n != null && String.valueOf(n.getPackageName()).startsWith("com.android.settings") && (PROTECTION.matcher(name).find() || (askFirst() && PROTECTION_FIRST.matcher(name).find())))
            throw new No("That setting protects the phone or its accounts, so only the user may open it.");
        if (risky(name) || (RISKY_ACT.matcher(purpose).find() && !ONLY_OPENS.matcher(purpose).matches()))
            needYes(yes, "this " + purpose + (name.isEmpty() ? "" : " (it presses \"" + name + "\")"));
        boolean hold = a.optBoolean("hold", false), ok = false;
        if (a.has("element"))
            for (AccessibilityNodeInfo p = n; p != null && !ok; p = p.getParent())
                if (hold ? p.isLongClickable() : p.isClickable()) {
                    ok = p.performAction(hold ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK);
                    break;
                }
        if (!ok) ok = stroke(x, y, x, y, hold ? 700 : 60);
        if (!ok) throw new No("The tap did not go through. Look again and retry.");
        return look("Tapped" + (name.isEmpty() ? "" : " \"" + name + "\"") + ".\n", false);
    }

    /** The smallest button or field at this point. */
    private static AccessibilityNodeInfo under(List<AccessibilityNodeInfo> roots, int x, int y) {
        AccessibilityNodeInfo best = null;
        long area = Long.MAX_VALUE;
        List<AccessibilityNodeInfo> todo = new ArrayList<>(roots);
        for (int i = 0; i < todo.size() && i < 3000; i++) {
            AccessibilityNodeInfo n = todo.get(i);
            if (n == null || !n.isVisibleToUser()) continue;
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            long size = (long) r.width() * r.height();
            if (acts(n) && r.contains(x, y) && size <= area) { best = n; area = size; }
            for (int c = 0; c < n.getChildCount(); c++) todo.add(n.getChild(c));
        }
        return best;
    }

    private JSONArray type(JSONObject a) throws No, JSONException {
        windows();
        String text = a.optString("text");
        AccessibilityNodeInfo n;
        if (a.has("element")) {
            n = element(a.getInt("element"));
            if (!n.isFocused()) { if (!n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) n.performAction(AccessibilityNodeInfo.ACTION_FOCUS); settle(); }
            windows();   // the tap may have opened another screen
            AccessibilityNodeInfo now = ui.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (now != null && now.isEditable()) n = now;   // many search bars open the real field when tapped
        } else n = ui.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (n == null || !n.isEditable()) throw new No("No text field is selected. Tap one first.");
        if (secret(n)) throw new No("That field is for a password, code or card. Only the user may fill it in.");
        String all = a.optBoolean("add", false) && n.getText() != null && !n.isShowingHintText() ? n.getText() + text : text;
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, all);
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) throw new No("This field did not accept typing.");
        return look("Typed.\n", false);
    }

    private static String about(AccessibilityNodeInfo n) {
        return n.getHintText() + " " + n.getContentDescription() + " " + n.getViewIdResourceName()
                + " " + (n.getLabeledBy() == null ? "" : n.getLabeledBy().getText());
    }

    private static boolean secret(AccessibilityNodeInfo n) {
        return n.isPassword() || SECRET_FIELD.matcher(about(n).replace('_', ' ')).find();
    }

    private JSONArray scroll(String dir) throws No, JSONException {
        windows();
        Rect s = size();
        float cx = s.width() / 2f, cy = s.height() / 2f, dy = s.height() * 0.2f, dx = s.width() * 0.3f;
        boolean ok;
        switch (dir) {
            case "down": ok = stroke(cx, cy + dy, cx, cy - dy, 350); break;
            case "up": ok = stroke(cx, cy - dy, cx, cy + dy, 350); break;
            case "right": ok = stroke(cx + dx, cy, cx - dx, cy, 300); break;
            case "left": ok = stroke(cx - dx, cy, cx + dx, cy, 300); break;
            default: throw new No("direction is down, up, left or right.");
        }
        if (!ok) throw new No("The scroll did not go through.");
        return look("Scrolled " + dir + ".\n", false);
    }

    private boolean stroke(float x1, float y1, float x2, float y2, long ms) {
        Path p = new Path();
        p.moveTo(x1, y1);
        if (x1 != x2 || y1 != y2) p.lineTo(x2, y2);
        return ui.gesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, ms)).build());
    }

    private JSONArray key(String key, boolean yes) throws No, JSONException {
        boolean ok;
        switch (key) {
            case "back": windows(); ok = ui.performGlobalAction(GLOBAL_ACTION_BACK); break;
            case "home": ok = ui.performGlobalAction(GLOBAL_ACTION_HOME); break;
            case "recents": ok = ui.performGlobalAction(GLOBAL_ACTION_RECENTS); break;
            case "notifications": ok = ui.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); break;
            case "quick_settings": ok = ui.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS); break;
            case "enter": {
                windows();
                AccessibilityNodeInfo n = ui.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                if (n == null || secret(n)) throw new No("No ordinary text field is selected.");
                if (!SEARCH_FIELD.matcher(about(n).replace('_', ' ')).find()) needYes(yes, "enter may send what is typed");
                ok = n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId()) || Shell.run("input", "keyevent", "66");
                break;
            }
            case "play_pause": return media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            case "next_track": return media(KeyEvent.KEYCODE_MEDIA_NEXT);
            case "previous_track": return media(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            default: throw new No("No such key.");
        }
        if (!ok) throw new No("The key did not work.");
        return look("Pressed " + key + ".\n", false);
    }

    private JSONArray media(int code) throws JSONException {
        AudioManager am = ui.getSystemService(AudioManager.class);
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        return text("Pressed. Whatever was playing last gets it.");
    }

    private JSONArray openApp(String name) throws No, JSONException {
        String want = name.toLowerCase(Locale.ROOT).trim();
        if (want.isEmpty()) throw new No("Which app?");
        PackageManager pm = ui.getPackageManager();
        ResolveInfo best = null;
        int top = 0;
        for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String l = ri.loadLabel(pm).toString().toLowerCase(Locale.ROOT).trim();
            int score = l.equals(want) ? 4 : l.startsWith(want) ? 3 : (" " + l + " ").contains(" " + want + " ") ? 2
                    : l.length() > 2 && (" " + want + " ").contains(" " + l + " ") ? 1 : 0;
            if (score > top) { top = score; best = ri; }
        }
        if (best == null) throw new No("\"" + name + "\" is not installed. Its website can be opened with open_link.");
        String pkg = best.activityInfo.packageName, label = best.loadLabel(pm).toString();
        if (privateApp(pkg, label)) throw new No("\"" + label + "\" is a banking, payment or password app. The user has to open it.");
        if (userOnly(pkg)) throw new No("Only the user may open \"" + label + "\".");
        Intent i = pm.getLaunchIntentForPackage(pkg);
        if (i == null) throw new No("\"" + label + "\" cannot be opened.");
        ui.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        EchoService.sleep(900);
        return look("Opened " + label + ".\n", false);
    }

    private JSONArray openLink(String url) throws No, JSONException {
        Uri u = Uri.parse(url.trim());
        String scheme = String.valueOf(u.getScheme()).toLowerCase(Locale.ROOT);
        if (!(scheme.equals("https") || scheme.equals("http")) || u.getHost() == null) throw new No("Only https:// and http:// links can be opened.");
        String host = u.getHost().toLowerCase(Locale.ROOT);
        if (host.equals("claude.ai") || host.endsWith(".claude.ai"))   // opens in Claude's own window, which ends the call
            throw new No("That link opens in Claude's own app and would end this call. Ask the user to open it after the call or on the laptop.");
        try {
            ui.startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (android.content.ActivityNotFoundException e) { throw new No("Nothing on the phone can open that link."); }
        EchoService.sleep(1500);
        return look("Opened " + u.getHost() + ".\n", false);
    }

    // ------------------------------------------------------------ "eyes up"

    private JSONArray camera(String kind) throws No, JSONException {
        boolean video = kind.equals("video");
        if (!video && !kind.equals("photo")) throw new No("Ask the user: Photo or video?");
        List<byte[]> shots;
        try { shots = EyesActivity.take(ui, video); }
        catch (java.util.concurrent.ExecutionException e) { throw new No(String.valueOf(e.getCause().getMessage())); }
        catch (Exception e) { throw new No("The camera did not answer. Ask the user to try again."); }
        JSONArray out = text(video ? "A silent video as " + shots.size() + " pictures, one second apart, in order." : "The photo.");
        int size = 0;
        for (byte[] s : shots) {
            size += s.length;
            out.put(new JSONObject().put("type", "image").put("mimeType", "image/jpeg").put("data", Base64.encodeToString(s, Base64.NO_WRAP)));
        }
        Log.i(ClaudeUi.TAG, "camera: " + kind + ", " + shots.size() + " pictures, " + size / 1024 + " KB");
        return out;
    }

    // ------------------------------------------------------------ a Claude Code session on the laptop

    private static final Pattern SEND = Pattern.compile("(?i)^send$");

    /** For trying it from adb, without a call. */
    static String tryCodeSession(ClaudeUi ui, String task, boolean yes) {
        try { return new Hands(ui).codeSession(task, yes).toString(); } catch (No | JSONException e) { return "no: " + e.getMessage(); }
    }

    /** Tasks the user said yes to during this call: {task, computer and folder that were read out}. */
    private static final List<String[]> waiting = new ArrayList<>();

    private static android.content.SharedPreferences memory(ClaudeUi ui) { return ui.getSharedPreferences("code", 0); }

    /**
     * Claude's app has one window, so opening a Code session there ends the call. During a call the task is therefore only
     * noted, after the user's spoken yes, and startWaiting() sends it once the call is over.
     */
    private JSONArray codeSession(String task, boolean yes) throws No, JSONException {
        if (task.isEmpty()) throw new No("What should the laptop do?");
        if (task.length() > 2000) throw new No("That task is too long. Keep it under 2000 characters.");
        String where = memory(ui).getString("where", "");
        if (!ui.inCall()) return text(open(task, yes ? where : null));   // only from adb
        needYes(yes, "a new Code session with this task" + (where.isEmpty() ? "" : ", on " + where) + ". It starts by itself when this call ends, because opening it now would cut the call");
        synchronized (waiting) {
            for (String[] w : waiting) if (w[0].equals(task)) return text("Already noted. It starts when this call ends.");
            waiting.add(new String[]{task, where});
        }
        return text("Noted, not started yet. It starts by itself as soon as this call ends. The call goes on, so ask if there is anything else.");
    }

    /** Called when a call is over: starts what the user agreed to during it. */
    static void startWaiting(EchoService s, ClaudeUi ui) {
        List<String[]> jobs;
        synchronized (waiting) { jobs = new ArrayList<>(waiting); waiting.clear(); }
        if (jobs.isEmpty()) return;
        EchoService.sleep(FaceView.GOODBYE_MS + 150);   // let the eyes leave first
        for (String[] job : jobs) {
            String result;
            try {
                if (s.getSystemService(KeyguardManager.class).isKeyguardLocked() && !s.openPhone()) throw new No("The phone was locked.");
                result = new Hands(ui).open(job[0], job[1]);
            } catch (No e) {
                result = "not started: " + e.getMessage();
                s.codeSessionLeft(link(job[0]), e.getMessage());
            }
            android.util.Log.i("HeyEcho", "code session after the call: " + result);
        }
    }

    private static Intent link(String task) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai/code/new").buildUpon().appendQueryParameter("q", task).build())
                .setPackage(ClaudeUi.CLAUDE).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Fills in a new Code session. Sends it only if it is for the computer and folder the user agreed to; null = do not send. */
    private String open(String task, String agreed) throws No {
        String back = Shell.frontApp();
        boolean send = agreed != null && !agreed.isEmpty();
        if (send) ui.coverOn();   // Claude's window is not shown
        boolean sent = false;
        try {
            try { ui.startActivity(link(task)); }
            catch (android.content.ActivityNotFoundException e) { throw new No("Claude's app on this phone cannot start Code sessions."); }
            AccessibilityNodeInfo field = null;
            for (int i = 0; i < 25 && (field = filled(task)) == null; i++) EchoService.sleep(200);
            if (field == null) throw new No("The Code session did not open with the task filled in.");
            String where = "";
            for (int i = 0; i < 8 && (where.isEmpty() || (send && !where.equals(agreed))); i++) { EchoService.sleep(250); where = where(field); }
            if (where.isEmpty()) throw new No("No computer is selected in the Code tab.");
            memory(ui).edit().putString("where", where).apply();
            if (!send) { if (agreed != null) throw new No("Check the computer, " + where + ", and press send."); return "Filled in, not sent, for: " + where; }
            if (!where.equals(agreed)) throw new No("It would run on " + where + ", not " + agreed + ".");
            AccessibilityNodeInfo button = ClaudeUi.find(ui.nodes(), SEND);
            if (filled(task) == null || button == null || !ClaudeUi.press(button)) throw new No("The send button could not be pressed.");
            for (int i = 0; i < 20 && !sent; i++) { EchoService.sleep(200); sent = filled(task) == null; }
            if (!sent) throw new No("Send was pressed, but the task is still there. Look before sending it again.");
            EchoService.sleep(1200);   // let it leave the phone before the app goes away
            ui.goBackTo(back);
            return "Started on " + where;
        } finally {
            if (send) { if (sent) ui.uncoverSoon(back); else ui.coverOff(); }
        }
    }

    /** The task field of a new Code session, if it holds exactly this text. */
    private AccessibilityNodeInfo filled(String task) {
        List<AccessibilityNodeInfo> all = ui.nodes();
        boolean code = false;
        for (AccessibilityNodeInfo n : all) code |= n.getText() != null && n.getText().toString().equalsIgnoreCase("New session");
        if (!code) return null;
        for (AccessibilityNodeInfo n : all) if (n.isEditable() && n.getText() != null && n.getText().toString().trim().equals(task)) return n;
        return null;
    }

    /** Computer and folder: the short labels just above the task field. */
    private String where(AccessibilityNodeInfo field) {
        Rect f = new Rect(), r = new Rect();
        field.getBoundsInScreen(f);
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        for (AccessibilityNodeInfo n : ui.nodes()) {
            if (n.getText() == null || n.isEditable() || n.getText().length() > 40 || !n.isVisibleToUser()) continue;
            n.getBoundsInScreen(r);
            if (r.bottom <= f.top && r.top > f.top - size().height() / 5 && r.top > size().height() / 5) names.add(n.getText().toString().trim());
        }
        return String.join(", ", names);
    }

    // ------------------------------------------------------------ settings

    private String setting(String what, String value, boolean yes) throws No {
        boolean on = value.equals("on") || value.equals("true"), off = value.equals("off") || value.equals("false");
        int level = -1;
        try { level = Integer.parseInt(value.replace("%", "").trim()); } catch (NumberFormatException ignored) { }
        boolean scale = what.equals("brightness") || what.endsWith("_volume");
        if (scale ? level < 0 || level > 100 : !on && !off) throw new No(scale ? "value is 0 to 100." : "value is on or off.");
        if (!scale && !what.equals("flashlight") && !Shell.ready()) throw new No("Shizuku is off, so settings cannot be changed. Ask the user to start it.");
        boolean cutsCall = what.equals("airplane_mode") ? on : off && (what.equals("wifi") || what.equals("mobile_data"));
        if (cutsCall) needYes(yes, "this can cut the phone's internet and end this call");
        String able = on ? "enable" : "disable", bit = on ? "1" : "0";
        switch (what) {
            case "location": sh("cmd location set-location-enabled " + on); return now(what, "cmd location is-location-enabled");
            case "wifi": sh("svc wifi " + able); return now(what, "settings get global wifi_on");
            case "mobile_data": sh("svc data " + able); return now(what, "settings get global mobile_data");
            case "bluetooth": sh("svc bluetooth " + able); return now(what, "settings get global bluetooth_on");
            case "airplane_mode": sh("cmd connectivity airplane-mode " + able); return now(what, "settings get global airplane_mode_on");
            case "do_not_disturb": sh("cmd notification set_dnd " + (on ? "priority" : "off")); return now(what, "settings get global zen_mode");
            case "dark_mode": sh("cmd uimode night " + (on ? "yes" : "no")); return now(what, "cmd uimode night");
            case "auto_rotate": sh("settings put system accelerometer_rotation " + bit); return now(what, "settings get system accelerometer_rotation");
            case "battery_saver": sh("cmd power set-mode " + bit); return now(what, "settings get global low_power");
            case "brightness":
                if (!Shell.ready()) throw new No("Shizuku is off, so brightness cannot be changed.");
                sh("settings put system screen_brightness_mode 0; settings put system screen_brightness " + Math.max(1, level * 255 / 100));
                return "Brightness is " + level + "%. Automatic brightness is now off.";
            case "flashlight": return torch(on);
            case "media_volume": return volume(AudioManager.STREAM_MUSIC, level);
            case "ring_volume": return volume(AudioManager.STREAM_RING, level);
            case "alarm_volume": return volume(AudioManager.STREAM_ALARM, level);
            case "call_volume": return volume(AudioManager.STREAM_VOICE_CALL, level);
            default: throw new No("No such setting.");
        }
    }

    /** Commands are fixed text; only checked words and numbers are ever put into them. */
    private static String sh(String cmd) {
        try {
            Process p = Shell.start("sh", "-c", cmd + " 2>&1");
            return new String(p.getInputStream().readAllBytes()).trim();
        } catch (Exception e) { return "failed"; }
    }

    private static String now(String what, String ask) {
        EchoService.sleep(1200);
        String s = sh(ask).replaceAll(".*: ", "");
        String word = s.matches("true|yes|[1-9]\\d*") ? "on" : s.matches("false|no|0") ? "off" : "in an unknown state (" + cut(s, 60) + ")";
        return "The phone now says " + what.replace('_', ' ') + " is " + word + ".";
    }

    private String volume(int stream, int level) throws No {
        AudioManager am = ui.getSystemService(AudioManager.class);
        int min = am.getStreamMinVolume(stream), max = am.getStreamMaxVolume(stream);
        try { am.setStreamVolume(stream, Math.max(min, Math.round(max * level / 100f)), 0); }
        catch (SecurityException e) { throw new No("Do not disturb is on, so Android refused. Turn it off first."); }
        return "Volume is " + 100 * am.getStreamVolume(stream) / max + "%.";
    }

    private String torch(boolean on) throws No {
        CameraManager cm = ui.getSystemService(CameraManager.class);
        try {
            for (String id : cm.getCameraIdList())
                if (Boolean.TRUE.equals(cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                    cm.setTorchMode(id, on);
                    return "The flashlight is " + (on ? "on" : "off") + ".";
                }
        } catch (CameraAccessException e) { throw new No("The camera is in use, so the flashlight cannot change."); }
        throw new No("This phone has no flashlight.");
    }
}
