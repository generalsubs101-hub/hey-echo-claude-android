package com.momen.heyecho;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Test commands from adb: am broadcast -n com.momen.heyecho/.ControlReceiver -a WAKE | LOOK | MUTE | END | DUMP | CUE | BYE | PAD | MOVE | HOME */
public class ControlReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        EchoService s = EchoService.instance;
        ClaudeUi ui = ClaudeUi.instance;
        String a = String.valueOf(i.getAction());
        if (a.equals("WAKE") && s != null) s.wake(false);
        else if (a.equals("LOOK") && s != null) s.wake(true);
        else if (a.equals("CUE") && s != null) new Thread(() -> s.askSilently(s.startRequest("cue"))).start();
        else if (a.equals("MOVE")) new Movement(c.getApplicationContext(), 60_000, seen -> android.util.Log.i("HeyEcho", "movement seen: " + seen)).start();   // no call
        else if (a.equals("HOME") && s != null) android.util.Log.i("HeyEcho", "welcome home, as if just back: " + s.tryWelcome());
        else if (a.equals("MUTE") && ui != null) ui.toggleMute();
        else if (a.equals("END") && ui != null) ui.endCall();
        else if (a.equals("BYE") && ui != null && !ui.inCall()) ui.tryGoodbye();
        else if (a.equals("PAD") && ui != null) new Thread(() -> android.util.Log.i("HeyEcho", "number pad found: " + new Unlocker(c).showPad(ui))).start();
        else if (a.equals("CODE") && ui != null) new Thread(() -> android.util.Log.i("HeyEcho", "code session: "
                + Hands.tryCodeSession(ui, String.valueOf(i.getStringExtra("task")), i.getBooleanExtra("yes", false)))).start();
        else if (a.equals("HEAR") && s != null) new Thread(s::tryRecordings).start();
        else if (a.equals("DUMP") && ui != null) ui.dump();
    }
}
