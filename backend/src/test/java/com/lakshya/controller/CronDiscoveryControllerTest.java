package com.lakshya.controller;
import com.lakshya.service.AutomaticDiscoveryService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class CronDiscoveryControllerTest {
 @Test void rejectsMissingOrInvalidKey(){
  var source=mock(AutomaticDiscoveryService.class);
  var api=new CronDiscoveryController(source,"a-very-long-independent-secret-of-32-plus-characters");
  assertEquals(HttpStatus.UNAUTHORIZED,api.discover(null,null).getStatusCode());
  assertEquals(HttpStatus.UNAUTHORIZED,api.discover("incorrect-key",null).getStatusCode());
  verifyNoInteractions(source);
 }
 @Test void refusesUnconfiguredCron(){
  var source=mock(AutomaticDiscoveryService.class);
  var api=new CronDiscoveryController(source,"");
  assertEquals(HttpStatus.SERVICE_UNAVAILABLE,api.discover("anything",null).getStatusCode());
  verifyNoInteractions(source);
 }
 @Test void runsDiscoveryWhenAuthorized(){
  var source=mock(AutomaticDiscoveryService.class);
  when(source.refresh()).thenReturn(new AutomaticDiscoveryService.DiscoverResult(0,0,"Himalayas",null,null,false,null));
  var api=new CronDiscoveryController(source,"a-very-long-independent-secret-of-32-plus-characters");
  assertEquals(HttpStatus.OK,api.discover("a-very-long-independent-secret-of-32-plus-characters",null).getStatusCode());
  verify(source).refresh();
 }
 @Test void acceptsTheOldHeaderName(){
  var source=mock(AutomaticDiscoveryService.class);
  when(source.refresh()).thenReturn(new AutomaticDiscoveryService.DiscoverResult(0,0,"Himalayas",null,null,false,null));
  var api=new CronDiscoveryController(source,"a-very-long-independent-secret-of-32-plus-characters");
  assertEquals(HttpStatus.OK,api.discover(null,"a-very-long-independent-secret-of-32-plus-characters").getStatusCode());
  assertEquals(HttpStatus.UNAUTHORIZED,api.discover(null,"wrong").getStatusCode());
 }
 @Test void treatsSkippedRefreshAsSuccess(){
  var source=mock(AutomaticDiscoveryService.class);
  when(source.refresh()).thenReturn(AutomaticDiscoveryService.DiscoverResult.skipped(java.time.Instant.now(),"Himalayas"));
  var api=new CronDiscoveryController(source,"a-very-long-independent-secret-of-32-plus-characters");
  assertEquals(HttpStatus.OK,api.discover("a-very-long-independent-secret-of-32-plus-characters",null).getStatusCode());
 }
}
