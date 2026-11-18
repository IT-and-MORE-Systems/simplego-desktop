package sentinelx.build;

/**
 * The git-ignored local.properties key {@code sentinelx.failServerCheck}: when "true", the server
 * check after every chat start fails without touching any server, so that the message of a
 * failed check can be tested on a phone (debug and staging builds). A release build never
 * does; setting the key for one fails the build.
 */
public final class FailServerCheck {
    public static final String KEY = "sentinelx.failServerCheck";

    private FailServerCheck() {
    }

    /** The value of the key: absent means off; anything but "true" or "false" is an error. */
    public static boolean parse(String value) {
        return TestSwitch.parse(KEY, value);
    }

    /** Fails if the switch is on and the build includes a release variant. */
    public static void checkRelease(boolean on, boolean buildsRelease) {
        TestSwitch.checkRelease(KEY, on, buildsRelease);
    }
}
