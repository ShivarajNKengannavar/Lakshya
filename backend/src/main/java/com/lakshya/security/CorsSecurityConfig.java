package com.lakshya.security;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.web.cors.*;
import org.springframework.web.filter.CorsFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;
import java.util.*;
@Configuration
public class CorsSecurityConfig {
 @Bean public FilterRegistrationBean<CorsFilter> apiCors(@Value("${lakshya.allowed-origins:}") String origins){
  CorsConfiguration c=new CorsConfiguration();
  c.setAllowedOrigins(Arrays.stream(origins.split(",")).map(String::trim).filter(s->s.startsWith("https://")||s.startsWith("http://localhost:")||s.startsWith("http://127.0.0.1:")).toList());
  c.setAllowedMethods(List.of("GET","POST","PUT","DELETE","OPTIONS"));
  c.setAllowedHeaders(List.of("Authorization","Content-Type"));
  c.setMaxAge(1800L);
  // Assisted Apply extension: read-only, authenticated by its own key header, never by cookies.
  CorsConfiguration ext=new CorsConfiguration();
  ext.setAllowedOriginPatterns(List.of("chrome-extension://*"));
  ext.setAllowedMethods(List.of("GET","OPTIONS"));
  ext.setAllowedHeaders(List.of("X-Lakshya-Extension-Key","X-JobPilot-Extension-Key"));
  ext.setAllowCredentials(false);
  ext.setMaxAge(1800L);
  UrlBasedCorsConfigurationSource source=new UrlBasedCorsConfigurationSource();
  // Registration order matters: the first matching pattern wins.
  source.registerCorsConfiguration("/api/extension/**",ext);
  source.registerCorsConfiguration("/api/**",c);
  FilterRegistrationBean<CorsFilter> bean=new FilterRegistrationBean<>(new CorsFilter(source));
  bean.setOrder(Ordered.HIGHEST_PRECEDENCE);return bean;
 }
}
