package org.nrg.containers.services.impl;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.nrg.framework.exceptions.NotFoundException;
import org.nrg.xft.event.persist.PersistentWorkflowI;
import org.nrg.xft.security.UserI;
import org.nrg.xnat.tracking.entities.EventTrackingData;
import org.nrg.xnat.tracking.entities.EventTrackingDataPojo;
import org.nrg.xnat.tracking.services.EventTrackingDataHibernateService;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.nrg.xft.event.persist.PersistentWorkflowUtils.COMPLETE;

public class BulkLaunchServiceImplTest {
    private static final String BULK_LAUNCH_ID = "bulk-7-1796426585153967";
    private static final String SIZE_KEY       = BULK_LAUNCH_ID + ":size";

    // XNAT's serializer leaves null fields out by default
    private final ObjectMapper mapper = new ObjectMapper().setSerializationInclusion(JsonInclude.Include.NON_NULL);

    private EventTrackingDataHibernateService storage;
    private UserI                             user;
    private BulkLaunchServiceImpl             service;

    @BeforeEach
    public void setUp() {
        storage = mock(EventTrackingDataHibernateService.class);
        user = user("admin", 7);
        service = spy(new BulkLaunchServiceImpl(storage, mapper));
    }

    @Test
    public void recordingASizeStoresItUnderItsOwnKey() throws Exception {
        final EventTrackingData record = new EventTrackingData(SIZE_KEY, 7);
        when(storage.createOrRestartWithKey(SIZE_KEY, 7)).thenReturn(record);

        service.recordSize(BULK_LAUNCH_ID, user, 5, 2);

        verify(storage).update(record);
        assertThat(mapper.readTree(record.getPayload()).path("total").asInt(), is(5));
        assertThat(mapper.readTree(record.getPayload()).path("steps").asInt(), is(2));
    }

    @Test
    public void onlyTheUserWhoLaunchedABatchGetsItsProgress() throws Exception {
        final UserI other = user("other", 8);
        // Even with tracking data of its own under the batch's size key
        recordedSize(other, 2, 1);

        assertThrows(NotFoundException.class, () -> service.getProgress(BULK_LAUNCH_ID, other));
        verify(service, never()).findWorkflows(any(), any());
    }

    @Test
    public void withARecordedSizeAnOrchestrationIsDoneWhenEachTargetHasRunEveryStep() throws Exception {
        recordedSize(user, 2, 2);
        workflows(workflow(1, "SESSION_1"), workflow(2, "SESSION_2"));

        final EventTrackingDataPojo betweenSteps = service.getProgress(BULK_LAUNCH_ID, user);
        assertThat(betweenSteps.getSucceeded(), is(nullValue()));
        assertThat(payload(betweenSteps).path("total").asInt(), is(2));
        assertThat(payload(betweenSteps).path("steps").asInt(), is(2));
        assertThat(payload(betweenSteps).path("successCount").asInt(), is(0));

        workflows(workflow(1, "SESSION_1"), workflow(2, "SESSION_2"), workflow(3, "SESSION_1"), workflow(4, "SESSION_2"));

        final EventTrackingDataPojo done = service.getProgress(BULK_LAUNCH_ID, user);
        assertThat(done.getSucceeded(), is(true));
        assertThat(done.getFinalMessage(), is("All jobs succeeded"));
        assertThat(payload(done).path("successCount").asInt(), is(2));
    }

    @Test
    public void withoutARecordedSizeABatchWithNoWorkflowsYetIsNotDone() throws Exception {
        noRecordedSize();
        workflows();

        final EventTrackingDataPojo progress = service.getProgress(BULK_LAUNCH_ID, user);

        assertThat(progress.getKey(), is(BULK_LAUNCH_ID));
        assertThat(progress.getSucceeded(), is(nullValue()));
        assertThat(progress.getFinalMessage(), is(nullValue()));
        assertThat(payload(progress).path("total").asInt(), is(0));
    }

    @Test
    public void withoutARecordedSizeTheTotalIsTheWorkflowsSavedSoFar() throws Exception {
        noRecordedSize();
        workflows(workflow(1, "SESSION_1"), workflow(2, "SESSION_2"));

        final EventTrackingDataPojo progress = service.getProgress(BULK_LAUNCH_ID, user);

        assertThat(progress.getSucceeded(), is(true));
        assertThat(payload(progress).path("total").asInt(), is(2));
        assertThat(payload(progress).path("steps").asInt(), is(1));
    }

    @Test
    public void thePayloadHasTheFieldsTheActivityTabReads() throws Exception {
        recordedSize(user, 1, 1);
        workflows(workflow(1, "SESSION_1"));

        final JsonNode payload = payload(service.getProgress(BULK_LAUNCH_ID, user));

        assertThat(fieldNames(payload), containsInAnyOrder("total", "steps", "successCount", "failureCount", "workflows", "itemSteps"));
        final JsonNode workflow = payload.path("workflows").path("1");
        assertThat(workflow.path("itemId").asText(), is("SESSION_1"));
        assertThat(workflow.path("status").asText(), is(COMPLETE));
        // Null on this workflow, and kept as null
        assertThat(workflow.has("containerId"), is(true));
        assertThat(workflow.has("scanId"), is(true));
        assertThat(workflow.has("currentStepId"), is(true));
        assertThat(workflow.has("pipelineName"), is(true));
        assertThat(workflow.has("details"), is(true));
    }

    private void recordedSize(final UserI owner, final int targets, final int steps) throws Exception {
        final EventTrackingData record = new EventTrackingData(SIZE_KEY, owner.getID());
        record.setPayload(mapper.createObjectNode().put("total", targets).put("steps", steps).toString());
        when(storage.findByKey(SIZE_KEY, owner.getID())).thenReturn(record);
    }

    private void noRecordedSize() throws Exception {
        when(storage.findByKey(SIZE_KEY, 7)).thenThrow(new NotFoundException("none"));
    }

    private void workflows(final PersistentWorkflowI... workflows) throws Exception {
        doReturn(Arrays.asList(workflows)).when(service).findWorkflows(BULK_LAUNCH_ID, user);
    }

    private JsonNode payload(final EventTrackingDataPojo progress) throws Exception {
        return mapper.readTree(progress.getPayload());
    }

    private static List<String> fieldNames(final JsonNode node) {
        final List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static UserI user(final String login, final int id) {
        final UserI user = mock(UserI.class);
        when(user.getLogin()).thenReturn(login);
        when(user.getUsername()).thenReturn(login);
        when(user.getID()).thenReturn(id);
        return user;
    }

    private static PersistentWorkflowI workflow(final int id, final String itemId) {
        final PersistentWorkflowI workflow = mock(PersistentWorkflowI.class);
        when(workflow.getWorkflowId()).thenReturn(id);
        when(workflow.getId()).thenReturn(itemId);
        when(workflow.getStatus()).thenReturn(COMPLETE);
        return workflow;
    }
}
