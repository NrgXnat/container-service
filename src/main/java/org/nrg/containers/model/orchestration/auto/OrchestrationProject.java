package org.nrg.containers.model.orchestration.auto;

import com.fasterxml.jackson.annotation.JsonInclude;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@JsonInclude
public class OrchestrationProject {
    private List<Orchestration> availableOrchestrations = new ArrayList<>();
    private Long selectedOrchestrationId;
    private Map<Long, List<Long>> wrapperIdsToEnable = new HashMap<>();
    private List<Orchestration> unavailableOrchestrations = new ArrayList<>();
    private Map<Long, List<Long>> wrapperIdsNeedingContainerManager = new HashMap<>();

    public OrchestrationProject() {}

    public OrchestrationProject(List<Orchestration> availableOrchestrations, Long selectedOrchestrationId) {
        this.availableOrchestrations = availableOrchestrations;
        this.selectedOrchestrationId = selectedOrchestrationId;
    }

    public List<Orchestration> getAvailableOrchestrations() {
        return availableOrchestrations;
    }

    public void setAvailableOrchestrations(List<Orchestration> availableOrchestrations) {
        this.availableOrchestrations = availableOrchestrations;
    }

    @Nullable
    public Long getSelectedOrchestrationId() {
        return selectedOrchestrationId;
    }

    public void setSelectedOrchestrationId(Long selectedOrchestrationId) {
        this.selectedOrchestrationId = selectedOrchestrationId;
    }

    /**
     * For each available orchestration, by id, the wrappers that aren't enabled for the project yet.
     * Selecting the orchestration enables them. Orchestrations with nothing left to enable have no entry.
     */
    public Map<Long, List<Long>> getWrapperIdsToEnable() {
        return wrapperIdsToEnable;
    }

    public void setWrapperIdsToEnable(Map<Long, List<Long>> wrapperIdsToEnable) {
        this.wrapperIdsToEnable = wrapperIdsToEnable;
    }

    /**
     * Orchestrations the user can't select for the project, because a Container Manager has to enable
     * one or more of their commands for it first. Always empty for a Container Manager.
     */
    public List<Orchestration> getUnavailableOrchestrations() {
        return unavailableOrchestrations;
    }

    public void setUnavailableOrchestrations(List<Orchestration> unavailableOrchestrations) {
        this.unavailableOrchestrations = unavailableOrchestrations;
    }

    /**
     * For each unavailable orchestration, by id, the wrappers a Container Manager has to enable for the project.
     */
    public Map<Long, List<Long>> getWrapperIdsNeedingContainerManager() {
        return wrapperIdsNeedingContainerManager;
    }

    public void setWrapperIdsNeedingContainerManager(Map<Long, List<Long>> wrapperIdsNeedingContainerManager) {
        this.wrapperIdsNeedingContainerManager = wrapperIdsNeedingContainerManager;
    }
}
