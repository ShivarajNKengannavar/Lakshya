package com.jobpilot.controller;

import com.jobpilot.entity.Device;
import com.jobpilot.service.DeviceKeyService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.List;

/**
 * Connected devices (owner sign-in only; ApiAccessFilter refuses device keys on these routes).
 * The full key is returned exactly once, in the create response.
 */
@RestController
@RequestMapping("/api/devices")
public class DeviceController {
 private final DeviceKeyService devices;
 public DeviceController(DeviceKeyService devices){this.devices=devices;}

 public record DeviceView(Long id,String name,String kind,String tokenHint,Instant createdAt,Instant lastUsedAt,Instant revokedAt){
  static DeviceView of(Device d){return new DeviceView(d.id,d.name,d.kind,d.tokenHint,d.createdAt,d.lastUsedAt,d.revokedAt);}
 }
 public record CreateRequest(String name,String kind){}
 public record Created(DeviceView device,String token){}

 @GetMapping public List<DeviceView> list(){return devices.list().stream().map(DeviceView::of).toList();}

 @PostMapping public Created create(@RequestBody CreateRequest request){
  try{
   DeviceKeyService.Issued issued=devices.create(request.name(),request.kind());
   return new Created(DeviceView.of(issued.device()),issued.token());
  }catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,e.getMessage());}
   catch(IllegalStateException e){throw new ResponseStatusException(HttpStatus.CONFLICT,e.getMessage());}
 }

 @DeleteMapping("/{id}") public ResponseEntity<Void> revoke(@PathVariable Long id){
  if(!devices.revoke(id))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  return ResponseEntity.noContent().build();
 }
}
