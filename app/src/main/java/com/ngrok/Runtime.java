package com.ngrok;

/**
 * Stands in for the ngrok library's own loader, which unpacks its engine to a temporary folder at run time.
 * Here the engine (jniLibs/libngrok_java.so) is installed with the app like any other native library.
 */
class Runtime {
    private static final Logger LOGGER = new Logger();

    public static Logger getLogger() { return LOGGER; }
    public static void load() { System.loadLibrary("ngrok_java"); }
    static native void init(Logger logger);

    /** Called by the engine. Only where a message came from is logged, since the text could hold the user's token. */
    static class Logger {
        public String getLevel() { return "warn"; }
        public void log(String level, String target, String message) { android.util.Log.w("HeyEcho", "ngrok " + level + " " + target); }
    }
}
