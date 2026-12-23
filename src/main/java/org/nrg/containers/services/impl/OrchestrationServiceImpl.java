package org.nrg.containers.services.impl;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.nrg.containers.model.command.auto.Command;
import org.nrg.containers.exceptions.UnauthorizedException;
import org.nrg.containers.model.command.entity.CommandVisibility;
import org.nrg.containers.model.command.entity.CommandWrapperEntity;
import org.nrg.containers.model.orchestration.auto.Orchestration;
import org.nrg.containers.model.orchestration.auto.OrchestrationProject;
import org.nrg.containers.model.orchestration.entity.OrchestrationEntity;
import org.nrg.containers.services.CommandEntityService;
import org.nrg.containers.services.CommandService;
import org.nrg.containers.services.ContainerConfigService;
import org.nrg.containers.services.OrchestrationEntityService;
import org.nrg.containers.services.OrchestrationService;
import org.nrg.framework.exceptions.NotFoundException;
import org.nrg.xft.security.UserI;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.annotation.Nullable;
import javax.transaction.Transactional;
import java.security.InvalidParameterException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class OrchestrationServiceImpl implements OrchestrationService {
    private final OrchestrationEntityService orchestrationEntityService;
    private final CommandEntityService commandEntityService;
    private final ContainerConfigService containerConfigService;
    private final CommandService commandService;

    @Autowired
    public OrchestrationServiceImpl(final OrchestrationEntityService orchestrationEntityService,
                                    final CommandEntityService commandEntityService,
                                    final ContainerConfigService containerConfigService,
                                    final CommandService commandService) {
        this.orchestrationEntityService = orchestrationEntityService;
        this.commandEntityService = commandEntityService;
        this.containerConfigService = containerConfigService;
        this.commandService = commandService;
    }

    @Override
    public Orchestration createOrUpdate(Orchestration orchestration)
            throws NotFoundException {
        List<CommandWrapperEntity> wrapperList = validatePojo(orchestration);
        return orchestrationEntityService.createOrUpdate(orchestration, wrapperList);
    }

    @Nullable
    public Orchestration retrieve(final long orchestrationId) throws NotFoundException {
       OrchestrationEntity oe =  orchestrationEntityService.get(orchestrationId);
       if (oe != null) {
           return oe.toPojo();
       }
       throw new NotFoundException("Could not find orchestration by id " + orchestrationId);
    }


    @Nullable
    @Override
    public Orchestration findWhereWrapperIsFirst(Orchestration.OrchestrationIdentifier oi) {
        long firstWrapperId = oi.firstWrapperId;
        if (firstWrapperId == 0L) {
            try {
                firstWrapperId = commandEntityService.getWrapper(oi.commandId, oi.wrapperName).getId();
            } catch (NotFoundException e) {
                return null;
            }
        }
        return orchestrationEntityService.findWhereWrapperIsFirst(oi.projectId, firstWrapperId);
    }

    @Nullable
    @Override
    public Command.CommandWrapper findNextWrapper(long orchestrationId, int currentStepIdx, long currentWrapperId) throws NotFoundException {
        return orchestrationEntityService.findNextWrapper(orchestrationId, currentStepIdx, currentWrapperId);
    }


    @Override
    public void setEnabled(long id, boolean enabled, UserI user) throws NotFoundException, ContainerConfigService.CommandConfigurationException {
        List<Long> wrapperIds = orchestrationEntityService.setEnabled(id, enabled);
        if (enabled) {
            for (Long wrapperId : wrapperIds) {
                containerConfigService.enableForSite(wrapperId, user.getUsername(), "Setup orchestration");
            }
        }
    }

    @Override
    public List<Orchestration> getAllPojos() {
        return orchestrationEntityService.getAllPojos();
    }

    @Override
    public OrchestrationProject getAvailableForProject(String project, boolean containerManager) {
        OrchestrationProject orchestrationProject =  orchestrationEntityService.getAvailableForProject(project);
        List<Orchestration> available = new ArrayList<>();
        Map<Long, List<Long>> wrapperIdsToEnable = new HashMap<>();
        List<Orchestration> unavailable = new ArrayList<>();
        Map<Long, List<Long>> wrapperIdsNeedingContainerManager = new HashMap<>();
        final Long selected = orchestrationProject.getSelectedOrchestrationId();
        for (Orchestration orch : orchestrationProject.getAvailableOrchestrations()) {
            List<Long> notEnabled = wrapperIdsNotEnabledForProject(project, orch);
            if (!containerManager) {
                List<Long> needContainerManager = notEnabled.stream()
                        .filter(w -> !projectOwnerMayEnable(project, w))
                        .collect(Collectors.toList());
                if (!needContainerManager.isEmpty()) {
                    // a private command isn't shown until it's enabled for the project, so neither is its orchestration,
                    // unless the project has it selected already
                    if (!Objects.equals(selected, orch.getId()) && needContainerManager.stream().anyMatch(this::isPrivate)) {
                        continue;
                    }
                    unavailable.add(orch);
                    wrapperIdsNeedingContainerManager.put(orch.getId(), needContainerManager);
                    continue;
                }
            }
            available.add(orch);
            if (!notEnabled.isEmpty()) {
                wrapperIdsToEnable.put(orch.getId(), notEnabled);
            }
        }
        // reported when it's unavailable too, so the page shows the project's selection and the owner can clear it
        Long selectedOrchestrationId = null;
        if (selected != null && (available.stream().anyMatch(o -> o.getId() == selected)
                || unavailable.stream().anyMatch(o -> o.getId() == selected))) {
            selectedOrchestrationId = selected;
        }
        OrchestrationProject result = new OrchestrationProject(available, selectedOrchestrationId);
        result.setWrapperIdsToEnable(wrapperIdsToEnable);
        result.setUnavailableOrchestrations(unavailable);
        result.setWrapperIdsNeedingContainerManager(wrapperIdsNeedingContainerManager);
        return result;
    }

    private List<Long> wrapperIdsNotEnabledForProject(String project, Orchestration orchestration) {
        return orchestration.getWrapperIds().stream()
                .filter(w -> !containerConfigService.isEnabledForProject(project, w))
                .collect(Collectors.toList());
    }

    /**
     * A project owner may enable a command for a project when it is enabled for the site and
     * {@link CommandService#projectOwnerMayEnable(String, long)} allows it. Protected and private commands
     * are enabled for a project by a Container Manager.
     */
    private boolean projectOwnerMayEnable(String project, long wrapperId) {
        if (!containerConfigService.isEnabledForSite(wrapperId)) {
            return false;
        }
        try {
            return commandService.projectOwnerMayEnable(project, wrapperId);
        } catch (NotFoundException e) {
            return false;
        }
    }

    private boolean isPrivate(long wrapperId) {
        try {
            return commandEntityService.getCommandByWrapperId(wrapperId).getVisibilityType() == CommandVisibility.PRIVATE_CONTAINER;
        } catch (NotFoundException e) {
            return false;
        }
    }

    @Override
    @Nullable
    public Orchestration findForProject(String project) {
        return orchestrationEntityService.findForProject(project);
    }

    @Override
    public void setProjectOrchestration(String project, long orchestrationId, UserI user, boolean containerManager)
            throws NotFoundException, ContainerConfigService.CommandConfigurationException, UnauthorizedException {
        Orchestration orchestration = retrieve(orchestrationId);
        List<Long> notEnabled = wrapperIdsNotEnabledForProject(project, orchestration);
        // checked first, so the refusal doesn't name an orchestration the user isn't shown
        if (!containerManager && !notEnabled.stream().allMatch(w -> projectOwnerMayEnable(project, w))) {
            throw new UnauthorizedException("Orchestration " + orchestrationId + " includes a command that a " +
                    "Container Manager has to enable for this project before the orchestration can be selected.");
        }
        if (!orchestration.isEnabled()) {
            throw new InvalidParameterException("Orchestration " + orchestration.getName() + " (" +
                    orchestrationId + ") cannot be added to a project because it is not enabled.");
        }
        // enable the commands first, so a failure leaves the project's selection as it was
        for (Long wrapperId : notEnabled) {
            containerConfigService.enableForProject(project, wrapperId, user.getUsername(), "Setup orchestration");
        }
        orchestrationEntityService.setProjectOrchestration(project, orchestrationId);
    }

    @Override
    public void delete(long id) {
        orchestrationEntityService.delete(id);
    }

    @Override
    public void removeProjectOrchestration(String project) {
        orchestrationEntityService.removeProjectOrchestration(project);
    }


    private List<CommandWrapperEntity> validatePojo(Orchestration orchestration)
            throws InvalidParameterException, NotFoundException {
        if (orchestration.getWrapperIds().size() < 2) {
            throw new InvalidParameterException("Orchestration of fewer than two wrappers is not allowed");
        }

        Set<String> contexts = new HashSet<>();
        List<Long> wrapperIds = orchestration.getWrapperIds();
        List<CommandWrapperEntity> wrapperList = new ArrayList<>();
        for (int i = 0; i < wrapperIds.size(); i++) {
            long wrapperId = wrapperIds.get(i);
            if (!containerConfigService.isEnabledForSite(wrapperId)) {
                throw new InvalidParameterException("Wrapper " + wrapperId + " not enabled for site");
            }
            CommandWrapperEntity cwe = commandEntityService.getWrapper(wrapperId);
            if (i == 0) {
                contexts.addAll(cwe.getContexts());
            } else {
                contexts.retainAll(cwe.getContexts());
                if (contexts.isEmpty()) {
                    throw new InvalidParameterException("Wrappers must all have a common context");
                }
            }
            wrapperList.add(cwe);
        }

        return wrapperList;
    }
}