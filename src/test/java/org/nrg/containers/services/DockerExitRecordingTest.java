package org.nrg.containers.services;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;
import org.nrg.containers.config.ContainerEntityTestConfig;
import org.nrg.containers.events.model.DockerContainerEvent;
import org.nrg.containers.model.container.auto.Container;
import org.nrg.containers.model.container.entity.ContainerEntity;
import org.nrg.containers.model.server.docker.Backend;
import org.nrg.xft.security.UserI;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * A Docker container's exit can be reported twice, by its "die" event and by the status updater, and each report
 * can be consumed on a different node. {@code addDockerExitEventToHistory} records only the first, by checking and
 * inserting under a lock on the container's row. Each transaction here stands in for a node. They aren't separate
 * nodes: they share this JVM, including the per-container {@code containerEventLocks} in
 * {@code addContainerHistoryItem}. In the concurrency test the first transaction releases that lock before the
 * second one starts, so the row lock is the only thing the second can wait on. Not {@code @Transactional}: the
 * transactions have to commit for the others to see them.
 */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(classes = ContainerEntityTestConfig.class)
public class DockerExitRecordingTest {
    private static final long FINISHED_AT_NANOS = 1795137025778357966L;
    private static final long DIE_EVENT_NANOS = FINISHED_AT_NANOS + 190_000_000L;

    @Autowired private ContainerEntityService containerEntityService;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final UserI user = Mockito.mock(UserI.class);
    private final List<Long> created = new ArrayList<>();
    private ExecutorService executor;

    @Before
    public void setUp() {
        executor = Executors.newFixedThreadPool(2);
    }

    @After
    public void tearDown() {
        executor.shutdownNow();
        transactionTemplate.execute(status -> {
            created.forEach(containerEntityService::delete);
            return null;
        });
    }

    @Test
    public void anExitIsRecordedOnce() {
        final String containerId = runningContainer("recorded-once");

        assertThat(containerEntityService.addDockerExitEventToHistory(dieEvent(containerId), user), is(notNullValue()));
        assertThat(containerEntityService.addDockerExitEventToHistory(exitReportedByTheUpdater(containerId), user), is(nullValue()));

        assertThat(exitsRecorded(containerId), is(1L));
    }

    @Test
    public void anExitForAContainerThatIsNotTrackedIsIgnored() {
        assertThat(containerEntityService.addDockerExitEventToHistory(dieEvent("not-tracked"), user), is(nullValue()));
    }

    /**
     * The second report waits on the first one's row lock while the first is uncommitted. Once the first commits,
     * the second sees its exit and records nothing. Without the lock, the second doesn't wait, sees no exit yet,
     * and records a second one, and both nodes go on to finalize the container.
     */
    @Test(timeout = 60_000)
    public void aSecondExitWaitsForTheFirstToCommitAndIsNotRecorded() throws Exception {
        final String containerId = runningContainer("reported-twice");
        final CountDownLatch firstRecorded = new CountDownLatch(1);
        final CountDownLatch commitFirst = new CountDownLatch(1);

        final Future<ContainerEntity> first = executor.submit(() -> transactionTemplate.execute(status -> {
            final ContainerEntity recorded = containerEntityService.addDockerExitEventToHistory(dieEvent(containerId), user);
            firstRecorded.countDown();
            try {
                commitFirst.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return recorded;
        }));
        assertTrue("the first exit was never recorded", firstRecorded.await(10, SECONDS));

        final Future<ContainerEntity> second = executor.submit(() ->
                containerEntityService.addDockerExitEventToHistory(exitReportedByTheUpdater(containerId), user));
        awaitATransactionWaitingForALock();
        assertFalse(second.isDone());

        commitFirst.countDown();
        assertThat(first.get(10, SECONDS), is(notNullValue()));
        assertThat(second.get(10, SECONDS), is(nullValue()));
        assertThat(exitsRecorded(containerId), is(1L));
    }

    /**
     * A transaction that loaded the container and its history before another one recorded the exit still sees that
     * exit. The locked load hands back the copy already in the session, as it was when it was loaded, so the check
     * has to ask the database.
     */
    @Test(timeout = 60_000)
    public void anExitRecordedAfterThisTransactionLoadedTheContainerIsSeen() {
        final String containerId = runningContainer("loaded-first");

        final ContainerEntity second = transactionTemplate.execute(status -> {
            assertThat(exitsIn(containerEntityService.retrieve(containerId)), is(0L));
            assertThat(inAnotherTransaction(() -> containerEntityService.addDockerExitEventToHistory(dieEvent(containerId), user)),
                       is(notNullValue()));
            return containerEntityService.addDockerExitEventToHistory(exitReportedByTheUpdater(containerId), user);
        });

        assertThat(second, is(nullValue()));
        assertThat(exitsRecorded(containerId), is(1L));
    }

    private <T> T inAnotherTransaction(final Callable<T> work) {
        try {
            return executor.submit(work).get(10, SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String runningContainer(final String containerId) {
        final ContainerEntity entity = transactionTemplate.execute(status -> containerEntityService.create(
                ContainerEntity.fromPojo(Container.builder()
                        .commandId(10L)
                        .wrapperId(100L)
                        .backend(Backend.DOCKER)
                        .containerId(containerId)
                        .userId("me")
                        .dockerImage("busybox:latest")
                        .commandLine("true")
                        .status("Running")
                        .build())));
        created.add(entity.getId());
        return containerId;
    }

    private long exitsRecorded(final String containerId) {
        return transactionTemplate.execute(status -> exitsIn(containerEntityService.retrieve(containerId)));
    }

    private static long exitsIn(final ContainerEntity containerEntity) {
        return containerEntity.getHistory().stream()
                .filter(history -> DockerContainerEvent.EXIT_STATUS.equals(history.getStatus()))
                .count();
    }

    private void awaitATransactionWaitingForALock() throws InterruptedException {
        final long deadline = System.nanoTime() + SECONDS.toNanos(10);
        while (jdbcTemplate.queryForObject("SELECT count(*) FROM pg_stat_activity " +
                                           "WHERE datname = current_database() AND wait_event_type = 'Lock'", Long.class) == 0) {
            if (System.nanoTime() > deadline) {
                fail("the second exit never waited for a lock");
            }
            Thread.sleep(20);
        }
    }

    private static DockerContainerEvent dieEvent(final String containerId) {
        return DockerContainerEvent.create(DockerContainerEvent.EXIT_STATUS, containerId,
                new Date(DIE_EVENT_NANOS / 1_000_000L), DIE_EVENT_NANOS, Collections.singletonMap("exitCode", "0"));
    }

    private static DockerContainerEvent exitReportedByTheUpdater(final String containerId) {
        return DockerContainerEvent.create(DockerContainerEvent.EXIT_STATUS, containerId,
                new Date(FINISHED_AT_NANOS / 1_000_000L), FINISHED_AT_NANOS, Collections.singletonMap("exitCode", "0"));
    }
}
