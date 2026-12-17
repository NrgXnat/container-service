package org.nrg.containers.services;

import org.nrg.containers.model.command.auto.Command;
import org.nrg.containers.model.orchestration.auto.Orchestration;
import org.nrg.containers.model.orchestration.auto.OrchestrationProject;
import org.nrg.containers.exceptions.UnauthorizedException;
import org.nrg.framework.exceptions.NotFoundException;
import org.nrg.xft.security.UserI;

import javax.annotation.Nullable;
import java.util.List;

public interface OrchestrationService {
    Orchestration createOrUpdate(Orchestration orchestration) throws NotFoundException;

    @Nullable
    Orchestration retrieve(final long orchestrationId) throws NotFoundException;

    @Nullable
    Orchestration findWhereWrapperIsFirst(Orchestration.OrchestrationIdentifier oi);

    @Nullable
    Command.CommandWrapper findNextWrapper(long orchestrationId, int currentStepIdx, long currentWrapperId)
            throws NotFoundException;

    void setEnabled(long id, boolean enabled, UserI user) throws NotFoundException, ContainerConfigService.CommandConfigurationException;

    List<Orchestration> getAllPojos();

    /**
     * The orchestrations for a project. An orchestration is available, so it can be selected, when each of its
     * commands is either enabled for the project already or one that a project owner may enable, which is a
     * public command. The rest are returned as unavailable, with the commands a Container Manager has to enable.
     * A Container Manager may enable any command, so every orchestration is available to one.
     *
     * @param project The project
     * @param containerManager Whether the user asking is a Container Manager
     */
    OrchestrationProject getAvailableForProject(String project, boolean containerManager);

    @Nullable
    Orchestration findForProject(String project);

    /**
     * Select an orchestration for a project and enable each of its commands for the project.
     *
     * @param containerManager Whether the user is a Container Manager
     * @throws UnauthorizedException If the orchestration isn't one the project can select: a command in it is
     *                               not enabled for the project, and it isn't one this user may enable
     */
    void setProjectOrchestration(String project, long orchestrationId, UserI user, boolean containerManager)
            throws NotFoundException, ContainerConfigService.CommandConfigurationException, UnauthorizedException;

    void removeProjectOrchestration(String project);

    void delete(long id);
}