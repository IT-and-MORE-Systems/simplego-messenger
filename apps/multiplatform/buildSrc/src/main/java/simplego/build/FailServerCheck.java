package simplego.build;

/**
 * The git-ignored local.properties key {@code simplego.failServerCheck}, so that the message of
 * a failed server check can be tested on a phone (debug and staging builds): with "true" the
 * server check after every chat start fails without touching any server; with "once" only the
 * check of the first chat start in a new app process fails, so that the way back can be tested.
 * A release build never does; setting the key for one fails the build.
 */
public final class FailServerCheck {
    public static final String KEY = "simplego.failServerCheck";

    /** The value of the switch; {@link #value} is the text of the BuildConfig field. */
    public enum Mode {
        OFF("off"), ON("true"), ONCE("once");

        public final String value;

        Mode(String value) {
            this.value = value;
        }
    }

    private FailServerCheck() {
    }

    /** Absent, empty or "false" is off, "true" is on, "once" is once; anything else is an error. */
    public static Mode parse(String value) {
        if (value == null) return Mode.OFF;
        String v = value.trim();
        if (v.isEmpty() || v.equals("false")) return Mode.OFF;
        if (v.equals("true")) return Mode.ON;
        if (v.equals("once")) return Mode.ONCE;
        throw new IllegalArgumentException(KEY + " in local.properties must be true, once or false");
    }

    /** Fails if the switch is on (true or once) and the build includes a release variant. */
    public static void checkRelease(Mode mode, boolean buildsRelease) {
        if (mode != Mode.OFF && buildsRelease) {
            throw new IllegalStateException(KEY + "=" + mode.value + " is for debug and staging builds only;"
                    + " remove it from local.properties to build a release");
        }
    }
}
