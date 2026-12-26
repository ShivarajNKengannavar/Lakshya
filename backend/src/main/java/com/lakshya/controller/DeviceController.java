package com.lakshya.controller;

import com.lakshya.entity.Device;
import com.lakshya.service.DeviceKeyService;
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
 private final com.lakshya.service.PairingService pairing;
 public DeviceController(DeviceKeyService devices,com.lakshya.service.PairingService pairing){this.devices=devices;this.pairing=pairing;}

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

 /** A six-digit code the phone app can type instead of a long key (replaces any earlier code). */
 @PostMapping("/pairing") public com.lakshya.service.PairingService.Started startPairing(@RequestBody CreateRequest request){
  try{return pairing.start(request.name(),request.kind());}
  catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,e.getMessage());}
 }
 /** Whether the phone has used the code yet (the website polls this while it shows the code). */
 @GetMapping("/pairing") public com.lakshya.service.PairingService.Status pairingStatus(){return pairing.status();}
 @DeleteMapping("/pairing") public ResponseEntity<Void> cancelPairing(){pairing.cancel();return ResponseEntity.noContent().build();}

 @DeleteMapping("/{id}") public ResponseEntity<Void> revoke(@PathVariable Long id){
  if(!devices.revoke(id))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  return ResponseEntity.noContent().build();
 }
}
