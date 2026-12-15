package org.nrg.containers.services;

import org.nrg.containers.events.model.ContainerEvent;
import org.nrg.containers.model.container.ContainerBuildDirRow;
import org.nrg.containers.model.container.entity.ContainerEntity;
import org.nrg.containers.model.container.entity.ContainerEntityHistory;
import org.nrg.framework.exceptions.NotFoundException;
import org.nrg.framework.orm.hibernate.BaseHibernateService;
import org.nrg.xft.security.UserI;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Date;
import java.util.List;

public interface ContainerEntityService extends BaseHibernateService<ContainerEntity> {
    ContainerEntity save(final ContainerEntity toCreate,
                         final UserI userI);

    ContainerEntity retrieve(final String containerId);
    ContainerEntity get(final String containerId) throws NotFoundException;
    void delete(final String containerId);

    List<ContainerEntity> getAll(Boolean nonfinalized, String project);
    List<ContainerEntity> getAll(Boolean nonfinalized);

    /**
     * The next batch of {@link #getAll()} in id order: up to {@code batchSize} containers with ids above
     * {@code afterId}, initialized.
     */
    List<ContainerEntity> getAllAfter(long afterId, int batchSize);

    /**
     * The next batch of {@link #getAll(Boolean, String) getAll(null, project)} in id order: up to {@code batchSize}
     * of the project's containers with ids above {@code afterId}, initialized.
     */
    List<ContainerEntity> getAllAfter(String project, long afterId, int batchSize);


    List<ContainerEntity> retrieveServices();
    List<Long> retrieveNonfinalizedServiceIds();
    List<String> retrieveDockerContainerIdsWithNoExit();

    List<ContainerBuildDirRow> retrieveBuildDirCandidates(Date statusTimeAfter, Date statusTimeBefore,
                                                          String buildPathPrefix);
    List<ContainerBuildDirRow> retrieveBuildDirRowsForLaunchGroups(Collection<Long> rootIds, String buildPathPrefix);

    ContainerEntity retrieveServiceForPoll(final long id);
    List<ContainerEntity> retrieveContainersInFinalizingState();
    List<ContainerEntity> retrieveServicesInWaitingState();

    int howManyContainersAreBeingFinalized();

    List<ContainerEntity> retrieveSetupContainersForParent(long parentId);
    List<ContainerEntity> retrieveWrapupContainersForParent(long parentId);

    ContainerEntity addContainerEventToHistory(final ContainerEvent containerEvent, final UserI userI);

    /**
     * Records a Docker container's exit, unless an exit is already recorded for it. A Docker container exits once,
     * but its exit can be reported twice: by the real "die" event, and by the status updater when it finds the
     * container exited without one. The two can be processed at the same time, on different nodes. Only one of them
     * is recorded: the check and the insert happen in one transaction that holds a lock on the container's row.
     *
     * @param exitEvent a Docker exit event
     * @param userI     the user the history entry is recorded as
     * @return the container, with the exit recorded; or null if it already had an exit recorded, or isn't tracked
     */
    @Nullable
    ContainerEntity addDockerExitEventToHistory(final ContainerEvent exitEvent, final UserI userI);

    ContainerEntityHistory addContainerHistoryItem(final ContainerEntity containerEntity,
                                                   final ContainerEntityHistory history, final UserI userI);

	int howManyContainersAreWaiting();
}
