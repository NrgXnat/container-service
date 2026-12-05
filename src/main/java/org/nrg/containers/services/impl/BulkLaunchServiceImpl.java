package org.nrg.containers.services.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.nrg.containers.model.bulklaunch.BulkLaunchId;
import org.nrg.containers.model.bulklaunch.BulkLaunchLog;
import org.nrg.containers.services.BulkLaunchService;
import org.nrg.framework.exceptions.NotFoundException;
import org.nrg.xdat.om.WrkWorkflowdata;
import org.nrg.xft.XFTItem;
import org.nrg.xft.event.persist.PersistentWorkflowI;
import org.nrg.xft.search.CriteriaCollection;
import org.nrg.xft.search.ItemSearch;
import org.nrg.xft.security.UserI;
import org.nrg.xnat.tracking.entities.EventTrackingData;
import org.nrg.xnat.tracking.entities.EventTrackingDataPojo;
import org.nrg.xnat.tracking.services.EventTrackingDataHibernateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
public class BulkLaunchServiceImpl implements BulkLaunchService {
    private static final String TOTAL = "total";
    private static final String STEPS = "steps";

    // The size is kept in XNAT's event tracking table, so XNAT's cleanup of old entries removes it
    private final EventTrackingDataHibernateService trackingDataService;
    private final ObjectMapper                      mapper;

    @Autowired
    public BulkLaunchServiceImpl(final EventTrackingDataHibernateService trackingDataService, final ObjectMapper mapper) {
        this.trackingDataService = trackingDataService;
        this.mapper = mapper;
    }

    @Override
    public void recordSize(final String bulkLaunchId, final UserI user, final int targets, final int steps) throws IllegalAccessException {
        final EventTrackingData trackingData = trackingDataService.createOrRestartWithKey(sizeKey(bulkLaunchId), user.getID());
        trackingData.setPayload(mapper.createObjectNode().put(TOTAL, targets).put(STEPS, steps).toString());
        trackingDataService.update(trackingData);
    }

    @Override
    public EventTrackingDataPojo getProgress(final String bulkLaunchId, final UserI user) throws NotFoundException, JsonProcessingException {
        if (!BulkLaunchId.isLaunchedBy(bulkLaunchId, user)) {
            throw new NotFoundException("No bulk launch " + bulkLaunchId + " by user " + user.getUsername());
        }
        final BulkLaunchLog bulkLaunchLog = new BulkLaunchLog();
        // The size is given before the workflows are added, since a target counts as succeeded at its last step and as
        // failed once
        final Optional<JsonNode> size = getRecordedSize(bulkLaunchId, user);
        size.ifPresent(recorded -> bulkLaunchLog.countTargets(recorded.path(STEPS).asInt(1)));
        try {
            final List<PersistentWorkflowI> workflows = findWorkflows(bulkLaunchId, user);
            workflows.forEach(bulkLaunchLog::addOrUpdateWorkflow);
            bulkLaunchLog.setTotal(size.map(recorded -> recorded.path(TOTAL).asInt(workflows.size())).orElse(workflows.size()));
        } catch (Exception e) {
            log.error("Querying for the workflows of bulk launch {} encountered an error", bulkLaunchId, e);
        }

        final EventTrackingDataPojo progress = new EventTrackingDataPojo(bulkLaunchId);
        progress.setPayload(mapper.writeValueAsString(bulkLaunchLog));
        if (bulkLaunchLog.isComplete()) {
            progress.setSucceeded(bulkLaunchLog.isSuccess());
        }
        progress.setFinalMessage(bulkLaunchLog.getMessage());
        return progress;
    }

    // The batch's workflows
    List<PersistentWorkflowI> findWorkflows(final String bulkLaunchId, final UserI user) throws Exception {
        final CriteriaCollection criteria = new CriteriaCollection("AND");
        criteria.addClause("wrk:workflowData.jobid", bulkLaunchId);
        final List<PersistentWorkflowI> workflows = new ArrayList<>();
        for (final Object item : ItemSearch.GetItems(criteria, user, false).getItems("wrk:workflowData.launch_time", "DESC")) {
            workflows.add(new WrkWorkflowdata((XFTItem) item));
        }
        return workflows;
    }

    // Not the batch's own ID: a page whose scripts predate this endpoint polls /xapi/event_tracking/{id}, and finding
    // nothing there, it stops with a warning instead of showing a payload it can't read
    private static String sizeKey(final String bulkLaunchId) {
        return bulkLaunchId + ":size";
    }

    private Optional<JsonNode> getRecordedSize(final String bulkLaunchId, final UserI user) {
        try {
            final String payload = trackingDataService.findByKey(sizeKey(bulkLaunchId), user.getID()).getPayload();
            return StringUtils.isBlank(payload) ? Optional.empty() : Optional.of(mapper.readTree(payload));
        } catch (NotFoundException e) {
            // Launched without a project: count the workflows saved so far
            return Optional.empty();
        } catch (JsonProcessingException e) {
            log.warn("Couldn't read the recorded size of bulk launch {}", bulkLaunchId, e);
            return Optional.empty();
        }
    }
}
