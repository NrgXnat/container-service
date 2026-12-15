package org.nrg.containers.model.bulklaunch;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.Getter;
import org.apache.commons.lang3.StringUtils;
import org.nrg.xft.event.persist.PersistentWorkflowI;
import org.nrg.xft.event.persist.PersistentWorkflowUtils;

import javax.annotation.Nullable;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A bulk launch's progress, built from its workflows each time it's read. The activity tab shows it, as
 * {@code activityMonitoring.js} reads it.
 */
@Getter
@JsonInclude
public class BulkLaunchLog {
    private int total = -1;
    private int steps = 1;
    private int successCount = 0;
    private int failureCount = 0;

    private final Map<Integer, WorkflowLog> workflows = new TreeMap<>();
    private final Map<String, Integer> itemSteps = new HashMap<>();
    @Getter(AccessLevel.NONE)
    private final Set<String> failedItems = new HashSet<>();
    // Whether the total counts the batch's targets, as recorded at launch, rather than its saved workflows
    @Getter(AccessLevel.NONE)
    private boolean countsTargets;

    public void setTotal(final int total) {
        this.total = total;
    }

    /**
     * Counts the batch's targets, using the size recorded when it was launched: each target runs this many steps, and
     * the total set afterwards is the number of targets. Call it before adding the workflows.
     *
     * @param steps the number of steps each target runs
     */
    public void countTargets(final int steps) {
        this.steps = steps;
        this.countsTargets = true;
    }

    public void addOrUpdateWorkflow(final PersistentWorkflowI workflow) {
        final Integer id = workflow.getWorkflowId();
        final String status = workflow.getStatus();
        final WorkflowLog lastLog = workflows.get(id);
        boolean statusRecorded = lastLog != null && lastLog.statusRecorded;
        if (!statusRecorded) {
            if (status.startsWith(PersistentWorkflowUtils.FAILED)) {
                // An orchestration that continues after a failed step can fail a target more than once. When the total
                // counts targets, count it once; when it counts workflows, count each failed workflow.
                if (!countsTargets || failedItems.add(getWorkflowItemId(workflow))) {
                    failureCount++;
                }
                statusRecorded = true;
            } else if (status.equals(PersistentWorkflowUtils.COMPLETE)) {
                // Keep track of completions so we know when we've completed all the steps
                final String itemId = getWorkflowItemId(workflow);
                final int count = itemSteps.getOrDefault(itemId, 0) + 1;
                itemSteps.put(itemId, count);
                if (count == steps) {
                    // if this is the last step, increment the success count
                    successCount++;
                }
                statusRecorded = true;
            }
        }
        workflows.put(id, new WorkflowLog(workflow, statusRecorded));
    }

    private String getWorkflowItemId(final PersistentWorkflowI workflow) {
        final String scanId = workflow.getScanId();
        return StringUtils.isNotBlank(scanId) ? workflow.getId() + "-" + scanId : workflow.getId();
    }

    @JsonIgnore
    public boolean isComplete() {
        return hasTotal() && successCount + failureCount == total;
    }

    @JsonIgnore
    public boolean isSuccess() {
        return hasTotal() && successCount == total;
    }

    @JsonIgnore
    @Nullable
    public String getMessage() {
        if (!hasTotal()) {
            return null;
        }
        if (isSuccess()) {
            return "All jobs succeeded";
        } else if (failureCount == total) {
            return "All jobs failed";
        } else {
            return successCount + " jobs succeed / " + failureCount + " jobs failed";
        }
    }

    private boolean hasTotal() {
        // A total of 0 means no workflow in the batch has been saved yet, so the batch can't be complete
        return total > 0;
    }

    // Keeps null fields, as XNAT's own log did. XNAT's serializer leaves them out by default.
    @Getter
    @JsonInclude
    public static class WorkflowLog {
        private final Integer id;
        private final String itemId;
        private final String status;
        private final String details;
        private final String containerId;
        private final String pipelineName;
        private final String justification;
        private final String src;
        private final String externalId;
        private final String type;
        private final String category;
        private final String itemType;
        private final String currentStepId;
        private final String stepDescription;
        private final Date launchTime;
        private final Date currentStepLaunchTime;
        private final String percentageComplete;
        private final String jobId;
        private final String scanId;
        private final boolean statusRecorded;

        public WorkflowLog(final PersistentWorkflowI workflow, final boolean statusRecorded) {
            this.id = workflow.getWorkflowId();
            this.itemId = workflow.getId();
            this.status = workflow.getStatus();
            this.details = workflow.getDetails();
            this.containerId = workflow.getComments();
            this.pipelineName = workflow.getPipelineName();
            this.justification = workflow.getJustification();
            this.src = workflow.getSrc();
            this.externalId = workflow.getExternalid();
            this.type = workflow.getType();
            this.category = workflow.getCategory();
            this.itemType = workflow.getDataType();
            this.currentStepId = workflow.getCurrentStepId();
            this.stepDescription = workflow.getStepDescription();
            this.launchTime = workflow.getLaunchTimeDate();
            this.currentStepLaunchTime = workflow.getCurrentStepLaunchTimeDate();
            this.percentageComplete = workflow.getPercentagecomplete();
            this.jobId = workflow.getJobid();
            this.scanId = workflow.getScanId();
            this.statusRecorded = statusRecorded;
        }
    }
}
