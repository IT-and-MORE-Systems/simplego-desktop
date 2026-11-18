package sentinelx.build;

/**
 * A test switch in the git-ignored local.properties, for our own debug and staging builds only
 * (ScreenCapture, FailServerCheck): absent or "false" is off, "true" is on, anything else is an
 * error, and a build that includes a release variant fails while the switch is on.
 */
public final class TestSwitch {
    private TestSwitch() {
    }

    public static boolean parse(String key, String value) {
        if (value == null) return false;
        String v = value.trim();
        if (v.equals("true")) return true;
        if (v.equals("false") || v.isEmpty()) return false;
        throw new IllegalArgumentException(key + " in local.properties must be true or false");
    }

    public static void checkRelease(String key, boolean on, boolean buildsRelease) {
        if (on && buildsRelease) {
            throw new IllegalStateException(key + "=true is for debug and staging builds only;"
                    + " remove it from local.properties to build a release");
        }
    }
}
