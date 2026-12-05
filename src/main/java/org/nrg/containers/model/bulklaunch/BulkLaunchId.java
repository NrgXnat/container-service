package org.nrg.containers.model.bulklaunch;

import org.apache.commons.lang3.StringUtils;
import org.nrg.xft.security.UserI;

import java.util.Random;

/**
 * A bulk launch's ID: "bulk-", the account ID of the user who launched it, a hyphen, and digits. Its workflows carry it
 * as their job ID, and only the user it names reads the batch's progress.
 */
public final class BulkLaunchId {
    private static final String PREFIX = "bulk-";

    private BulkLaunchId() {
    }

    public static String create(final UserI user) {
        return PREFIX + user.getID() + "-" + System.currentTimeMillis() + new Random().nextInt(1000);
    }

    /**
     * Whether the ID was created for this user. The account ID is followed by a hyphen and only digits, so user 7
     * doesn't match user 71's IDs, and IDs made before, which start with a login, match no one.
     */
    public static boolean isLaunchedBy(final String bulkLaunchId, final UserI user) {
        final String prefix = PREFIX + user.getID() + "-";
        return StringUtils.startsWith(bulkLaunchId, prefix) && StringUtils.isNumeric(bulkLaunchId.substring(prefix.length()));
    }
}
