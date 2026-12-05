package org.nrg.containers.model.bulklaunch;

import org.junit.jupiter.api.Test;
import org.nrg.xft.event.persist.PersistentWorkflowI;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.nrg.xft.event.persist.PersistentWorkflowUtils.COMPLETE;
import static org.nrg.xft.event.persist.PersistentWorkflowUtils.FAILED;
import static org.nrg.xft.event.persist.PersistentWorkflowUtils.RUNNING;

/**
 * A batch's log is built from its workflows each time it's read. With the size recorded at launch, the total is the
 * number of targets and the steps are each target's commands. Without it, the total is the number of workflows saved
 * so far, so a batch read before its first workflow is saved has a total of 0.
 */
public class BulkLaunchLogTest {
    @Test
    public void aBatchWithNoWorkflowsYetIsNotComplete() {
        final BulkLaunchLog batch = logOf();

        assertThat(batch.isComplete(), is(false));
        assertThat(batch.isSuccess(), is(false));
        assertThat(batch.getMessage(), is(nullValue()));
    }

    @Test
    public void aBatchWithoutATotalIsNotComplete() {
        final BulkLaunchLog batch = new BulkLaunchLog();

        assertThat(batch.isComplete(), is(false));
        assertThat(batch.isSuccess(), is(false));
        assertThat(batch.getMessage(), is(nullValue()));
    }

    @Test
    public void aBatchWithAWorkflowStillRunningIsNotComplete() {
        final BulkLaunchLog batch = logOf(COMPLETE, RUNNING);

        assertThat(batch.isComplete(), is(false));
        assertThat(batch.isSuccess(), is(false));
    }

    @Test
    public void aBatchWhoseWorkflowsAllCompletedSucceeded() {
        final BulkLaunchLog batch = logOf(COMPLETE, COMPLETE);

        assertThat(batch.isComplete(), is(true));
        assertThat(batch.isSuccess(), is(true));
        assertThat(batch.getMessage(), is("All jobs succeeded"));
    }

    @Test
    public void aBatchWhoseWorkflowsAllFailedFailed() {
        final BulkLaunchLog batch = logOf(FAILED, FAILED + " (Staging)");

        assertThat(batch.isComplete(), is(true));
        assertThat(batch.isSuccess(), is(false));
        assertThat(batch.getMessage(), is("All jobs failed"));
    }

    @Test
    public void aBatchWithSuccessesAndFailuresFailed() {
        final BulkLaunchLog batch = logOf(COMPLETE, FAILED);

        assertThat(batch.isComplete(), is(true));
        assertThat(batch.isSuccess(), is(false));
        assertThat(batch.getMessage(), is("1 jobs succeed / 1 jobs failed"));
    }

    @Test
    public void anOrchestrationBetweenStepsIsNotComplete() {
        final BulkLaunchLog batch = targetsLogOf(2, 2, workflow(1, "SESSION_1", COMPLETE), workflow(2, "SESSION_2", COMPLETE));

        assertThat(batch.isComplete(), is(false));
        assertThat(batch.isSuccess(), is(false));
    }

    @Test
    public void anOrchestrationWhoseTargetsRanEveryStepSucceeded() {
        final BulkLaunchLog batch = targetsLogOf(2, 2, workflow(1, "SESSION_1", COMPLETE), workflow(2, "SESSION_2", COMPLETE),
                                                 workflow(3, "SESSION_1", COMPLETE), workflow(4, "SESSION_2", COMPLETE));

        assertThat(batch.isComplete(), is(true));
        assertThat(batch.isSuccess(), is(true));
        assertThat(batch.getMessage(), is("All jobs succeeded"));
    }

    @Test
    public void anOrchestrationTargetThatFailedAStepIsDone() {
        final BulkLaunchLog batch = targetsLogOf(2, 2, workflow(1, "SESSION_1", FAILED), workflow(2, "SESSION_2", COMPLETE),
                                                 workflow(3, "SESSION_2", COMPLETE));

        assertThat(batch.isComplete(), is(true));
        assertThat(batch.isSuccess(), is(false));
        assertThat(batch.getMessage(), is("1 jobs succeed / 1 jobs failed"));
    }

    @Test
    public void anOrchestrationThatContinuesAfterAFailedStepCountsEachTargetOnce() {
        final BulkLaunchLog batch = targetsLogOf(2, 2, workflow(1, "SESSION_1", FAILED), workflow(2, "SESSION_2", COMPLETE),
                                                 workflow(3, "SESSION_1", FAILED), workflow(4, "SESSION_2", COMPLETE));

        assertThat(batch.isComplete(), is(true));
        assertThat(batch.isSuccess(), is(false));
        assertThat(batch.getMessage(), is("1 jobs succeed / 1 jobs failed"));
    }

    @Test
    public void anOrchestrationOnScansCountsEachScanAsATarget() {
        final BulkLaunchLog batch = targetsLogOf(2, 2, scanWorkflow(1, "SESSION_1", "1", COMPLETE), scanWorkflow(2, "SESSION_1", "2", COMPLETE),
                                                 scanWorkflow(3, "SESSION_1", "1", COMPLETE));

        assertThat(batch.isComplete(), is(false));
        assertThat(batch.getSuccessCount(), is(1));
    }

    @Test
    public void withoutARecordedSizeEachFailedWorkflowCounts() {
        // Without a recorded size the total counts workflows, so a target that fails two steps of an orchestration
        // that continues after a failure is two of them
        final BulkLaunchLog batch = new BulkLaunchLog();
        batch.addOrUpdateWorkflow(workflow(1, "SESSION_1", FAILED));
        batch.addOrUpdateWorkflow(workflow(2, "SESSION_1", FAILED));
        batch.setTotal(2);

        assertThat(batch.isComplete(), is(true));
        assertThat(batch.isSuccess(), is(false));
        assertThat(batch.getMessage(), is("All jobs failed"));
    }

    @Test
    public void aBatchWithTargetsNotYetSavedIsNotComplete() {
        final BulkLaunchLog batch = targetsLogOf(3, 1, workflow(1, "SESSION_1", COMPLETE), workflow(2, "SESSION_2", COMPLETE));

        assertThat(batch.isComplete(), is(false));
        assertThat(batch.isSuccess(), is(false));
    }

    // Builds the log as BulkLaunchServiceImpl does with a recorded size: count targets of so many steps, add each saved
    // workflow, then set the total to the number of targets.
    private static BulkLaunchLog targetsLogOf(final int targets, final int steps, final PersistentWorkflowI... workflows) {
        final BulkLaunchLog batch = new BulkLaunchLog();
        batch.countTargets(steps);
        for (final PersistentWorkflowI workflow : workflows) {
            batch.addOrUpdateWorkflow(workflow);
        }
        batch.setTotal(targets);
        return batch;
    }

    // Builds the log as BulkLaunchServiceImpl does without a recorded size: add each saved workflow, then set the total
    // to the count.
    private static BulkLaunchLog logOf(final String... statuses) {
        final BulkLaunchLog batch = new BulkLaunchLog();
        for (int index = 0; index < statuses.length; index++) {
            batch.addOrUpdateWorkflow(workflow(index + 1, "SESSION_" + (index + 1), statuses[index]));
        }
        batch.setTotal(statuses.length);
        return batch;
    }

    private static PersistentWorkflowI workflow(final int id, final String itemId, final String status) {
        final PersistentWorkflowI workflow = mock(PersistentWorkflowI.class);
        when(workflow.getWorkflowId()).thenReturn(id);
        when(workflow.getId()).thenReturn(itemId);
        when(workflow.getStatus()).thenReturn(status);
        return workflow;
    }

    private static PersistentWorkflowI scanWorkflow(final int id, final String itemId, final String scanId, final String status) {
        final PersistentWorkflowI workflow = workflow(id, itemId, status);
        when(workflow.getScanId()).thenReturn(scanId);
        return workflow;
    }
}
