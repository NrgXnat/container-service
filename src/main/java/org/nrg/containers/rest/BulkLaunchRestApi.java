package org.nrg.containers.rest;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.nrg.containers.services.BulkLaunchService;
import org.nrg.framework.annotations.XapiRestController;
import org.nrg.framework.exceptions.NotFoundException;
import org.nrg.xapi.rest.AbstractXapiRestController;
import org.nrg.xapi.rest.XapiRequestMapping;
import org.nrg.xdat.security.services.RoleHolder;
import org.nrg.xdat.security.services.UserManagementServiceI;
import org.nrg.xnat.tracking.entities.EventTrackingDataPojo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;

import static org.nrg.xdat.security.helpers.AccessLevel.Authenticated;
import static org.springframework.web.bind.annotation.RequestMethod.GET;

@XapiRestController
@Api("API for the progress of a bulk container launch")
public class BulkLaunchRestApi extends AbstractXapiRestController {
    private final BulkLaunchService bulkLaunchService;

    @Autowired
    public BulkLaunchRestApi(final BulkLaunchService bulkLaunchService,
                             final UserManagementServiceI userManagementService,
                             final RoleHolder roleHolder) {
        super(userManagementService, roleHolder);
        this.bulkLaunchService = bulkLaunchService;
    }

    @XapiRequestMapping(value = "/containers/bulk-launches/{bulkLaunchId}", method = GET,
                        produces = MediaType.APPLICATION_JSON_VALUE, restrictTo = Authenticated)
    @ApiOperation(value = "Get the progress of a bulk launch",
                  notes = "Built from the batch's workflows, for the user who launched it. The Activity tab polls it.")
    public ResponseEntity<EventTrackingDataPojo> getBulkLaunchProgress(final @PathVariable String bulkLaunchId) throws JsonProcessingException {
        try {
            return ResponseEntity.ok(bulkLaunchService.getProgress(bulkLaunchId, getSessionUser()));
        } catch (NotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }
}
