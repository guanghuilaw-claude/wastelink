package com.wastelink.fleet;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.wastelink.fleet.FleetDtos.DriverRequest;
import com.wastelink.fleet.FleetDtos.DriverView;
import com.wastelink.fleet.FleetDtos.VehicleRequest;
import com.wastelink.fleet.FleetDtos.VehicleView;

import jakarta.validation.Valid;

@RestController
public class FleetController {

    private final FleetService service;

    public FleetController(FleetService service) {
        this.service = service;
    }

    @GetMapping("/api/vehicles")
    public List<VehicleView> vehicles() {
        return service.listVehicles();
    }

    @PostMapping("/api/vehicles")
    @ResponseStatus(HttpStatus.CREATED)
    public VehicleView createVehicle(@Valid @RequestBody VehicleRequest req) {
        return service.createVehicle(req);
    }

    @PutMapping("/api/vehicles/{id}")
    public VehicleView updateVehicle(@PathVariable Long id, @Valid @RequestBody VehicleRequest req) {
        return service.updateVehicle(id, req);
    }

    @GetMapping("/api/drivers")
    public List<DriverView> drivers() {
        return service.listDrivers();
    }

    @PostMapping("/api/drivers")
    @ResponseStatus(HttpStatus.CREATED)
    public DriverView createDriver(@Valid @RequestBody DriverRequest req) {
        return service.createDriver(req);
    }

    @PutMapping("/api/drivers/{id}")
    public DriverView updateDriver(@PathVariable Long id, @Valid @RequestBody DriverRequest req) {
        return service.updateDriver(id, req);
    }
}
