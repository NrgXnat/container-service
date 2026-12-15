package org.nrg.containers.services;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.nrg.framework.exceptions.NotFoundException;
import org.nrg.xft.security.UserI;
import org.nrg.xnat.tracking.entities.EventTrackingDataPojo;

/**
 * Tracks the progress of a bulk launch for the Activity tab. A batch's workflows carry its bulk launch ID as their job
 * ID, and its progress is built from them each time it's read.
 */
public interface BulkLaunchService {
    /**
     * Records a bulk launch's size. With it, the batch's progress counts its targets, not the workflows saved so far,
     * so it isn't complete until each target has run all its steps or failed one. Call it once the batch's targets
     * are queued, before answering the launch request.
     *
     * @param bulkLaunchId the bulk launch ID
     * @param user         the user who launched the batch
     * @param targets      the number of targets queued
     * @param steps        the number of steps each target runs: 1, or the number of commands in an orchestration
     * @throws IllegalAccessException if the tracking data under this batch's key can't be written
     */
    void recordSize(String bulkLaunchId, UserI user, int targets, int steps) throws IllegalAccessException;

    /**
     * Builds the progress of a batch the user launched, from the batch's workflows and the size recorded at launch, if
     * any. Without a size, the total is the number of workflows saved so far.
     *
     * @param bulkLaunchId the bulk launch ID
     * @param user         the user asking
     * @return the progress, in the form XNAT's event tracking API uses, with the batch's log as its payload
     * @throws NotFoundException       if the ID isn't one created for this user
     * @throws JsonProcessingException if the log can't be written as JSON
     */
    EventTrackingDataPojo getProgress(String bulkLaunchId, UserI user) throws NotFoundException, JsonProcessingException;
}
