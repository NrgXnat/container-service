package org.nrg.containers;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.nrg.containers.config.OrchestrationTestConfig;
import org.nrg.containers.model.command.auto.Command;
import org.nrg.containers.model.command.auto.Command.CommandWrapper;
import org.nrg.containers.model.command.entity.CommandVisibility;
import org.nrg.containers.services.CommandService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertThat;
import static org.nrg.containers.utils.TestingUtils.BUSYBOX;

@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(classes = OrchestrationTestConfig.class)
public class ProjectOwnerMayEnableTest {
    private static final String PROJECT = "project";
    private static final String OTHER_PROJECT = "other-project";
    private static final String USERNAME = "username";

    @Autowired private CommandService commandService;

    private Command command;
    private long wrapperId;

    @Before
    public void setup() throws Exception {
        command = commandService.create(Command.builder()
                .name("a-command")
                .image(BUSYBOX)
                .version("0")
                .commandLine("echo hi")
                .addCommandWrapper(CommandWrapper.builder()
                        .name("a-wrapper")
                        .contexts("xnat:imageSessionData")
                        .build())
                .build());
        wrapperId = command.xnatCommandWrappers().get(0).id();
        commandService.enableForSite(wrapperId, USERNAME, "test");
    }

    @After
    public void cleanup() {
        for (Command cmd : commandService.getAll()) {
            commandService.delete(cmd);
        }
    }

    @Test
    @DirtiesContext
    public void testPublicCommand() throws Exception {
        assertThat(commandService.projectOwnerMayEnable(PROJECT, wrapperId), is(true));
        assertThat(commandService.projectOwnerMayEnable(PROJECT, command.id(), "a-wrapper"), is(true));

        commandService.enableForProject(PROJECT, wrapperId, USERNAME, "test");
        assertThat(commandService.projectOwnerMayEnable(PROJECT, wrapperId), is(true));
        assertThat(commandService.projectOwnerMayEnable(OTHER_PROJECT, wrapperId), is(true));
    }

    @Test
    @DirtiesContext
    public void testProtectedCommand() throws Exception {
        assertRestricted(CommandVisibility.PROTECTED_CONTAINER);
    }

    @Test
    @DirtiesContext
    public void testPrivateCommand() throws Exception {
        assertRestricted(CommandVisibility.PRIVATE_CONTAINER);
    }

    private void assertRestricted(final CommandVisibility visibility) throws Exception {
        commandService.update(command.toBuilder().visibility(visibility.getVisibilityType()).build());
        assertThat(commandService.projectOwnerMayEnable(PROJECT, wrapperId), is(false));
        assertThat(commandService.projectOwnerMayEnable(PROJECT, command.id(), "a-wrapper"), is(false));

        // Enabled for one project (by a Container Manager): that project's owner may enable it, others may not
        commandService.enableForProject(PROJECT, wrapperId, USERNAME, "test");
        assertThat(commandService.projectOwnerMayEnable(PROJECT, wrapperId), is(true));
        assertThat(commandService.projectOwnerMayEnable(OTHER_PROJECT, wrapperId), is(false));

        // Disabled for the project again: the owner can't turn it back on
        commandService.disableForProject(PROJECT, wrapperId, USERNAME, "test");
        assertThat(commandService.projectOwnerMayEnable(PROJECT, wrapperId), is(false));

        // Made public: any project's owner may enable it
        commandService.update(commandService.get(command.id()).toBuilder()
                .visibility(CommandVisibility.PUBLIC_CONTAINER.getVisibilityType()).build());
        assertThat(commandService.projectOwnerMayEnable(OTHER_PROJECT, wrapperId), is(true));
    }
}
