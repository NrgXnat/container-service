package org.nrg.containers.model.bulklaunch;

import org.junit.jupiter.api.Test;
import org.nrg.xft.security.UserI;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class BulkLaunchIdTest {
    @Test
    public void anIdNamesTheUserWhoLaunchedTheBatch() {
        final String id = BulkLaunchId.create(user("lab", 7));

        assertThat(id.matches("bulk-7-[0-9]+"), is(true));
        assertThat(BulkLaunchId.isLaunchedBy(id, user("lab", 7)), is(true));
        assertThat(BulkLaunchId.isLaunchedBy(id, user("other", 8)), is(false));
    }

    @Test
    public void anAccountIdThatBeginsAnotherDoesntMatchTheOthersIds() {
        assertThat(BulkLaunchId.isLaunchedBy(BulkLaunchId.create(user("lab", 71)), user("other", 7)), is(false));
        assertThat(BulkLaunchId.isLaunchedBy(BulkLaunchId.create(user("lab", 7)), user("other", 71)), is(false));
    }

    @Test
    public void aNewAccountWithTheSameLoginDoesntMatchTheOldOnesIds() {
        assertThat(BulkLaunchId.isLaunchedBy(BulkLaunchId.create(user("lab", 7)), user("lab", 12)), is(false));
    }

    @Test
    public void idsMadeBeforeMatchNoOne() {
        // Container service made them from the login and digits, with no hyphen between
        assertThat(BulkLaunchId.isLaunchedBy("bulk-lab1796426585153967", user("lab", 7)), is(false));
        assertThat(BulkLaunchId.isLaunchedBy("bulk-lab-21796426585153967", user("lab", 7)), is(false));
        assertThat(BulkLaunchId.isLaunchedBy("bulk-7-", user("lab", 7)), is(false));
        assertThat(BulkLaunchId.isLaunchedBy("some-other-key", user("lab", 7)), is(false));
    }

    private static UserI user(final String login, final int id) {
        final UserI user = mock(UserI.class);
        when(user.getLogin()).thenReturn(login);
        when(user.getID()).thenReturn(id);
        return user;
    }
}
