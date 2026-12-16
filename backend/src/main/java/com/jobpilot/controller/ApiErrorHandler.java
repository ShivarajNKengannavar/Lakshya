package com.jobpilot.controller;

import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;

@RestControllerAdvice
public class ApiErrorHandler {
 @ExceptionHandler(MethodArgumentNotValidException.class)
 public ResponseEntity<Map<String,Object>> validation(MethodArgumentNotValidException ex){
  String message=ex.getBindingResult().getFieldErrors().stream()
   .findFirst().map(e->e.getField()+": "+e.getDefaultMessage()).orElse("Invalid input");
  return ResponseEntity.badRequest().body(Map.of("detail",message,"time",Instant.now().toString()));
 }
 @ExceptionHandler(ResponseStatusException.class)
 public ResponseEntity<Map<String,Object>> known(ResponseStatusException ex){
  String detail=ex.getReason()==null?"Request rejected":ex.getReason();
  return ResponseEntity.status(ex.getStatusCode()).body(Map.of("detail",detail,"time",Instant.now().toString()));
 }
}
