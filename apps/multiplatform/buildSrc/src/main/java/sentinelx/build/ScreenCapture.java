package sentinelx.build;

/**
 * The git-ignored local.properties key {@code sentinelx.allowScreenCapture}: when "true", the
 * calculator and the setup leave FLAG_SECURE off, for our own test and recording builds
 * (debug and staging). A release build never does; setting the key for one fails the build.
 */
public final class ScreenCapture {
    public static final String KEY = "sentinelx.allowScreenCapture";

    private ScreenCapture() {
    }

    /** The value of the key: absent means off; anything but "true" or "false" is an error. */
    public static boolean parse(String value) {
        if (value == null) return false;
        String v = value.trim();
        if (v.equals("true")) return true;
        if (v.equals("false") || v.isEmpty()) return false;
        throw new IllegalArgumentException(KEY + " in local.properties must be true or false");
    }

    /** Fails if the switch is on and the build includes a release variant. */
    public static void checkRelease(boolean allow, boolean buildsRelease) {
        if (allow && buildsRelease) {
            throw new IllegalStateException(KEY + "=true is for debug and staging builds only;"
                    + " remove it from local.properties to build a release");
        }
    }
}
