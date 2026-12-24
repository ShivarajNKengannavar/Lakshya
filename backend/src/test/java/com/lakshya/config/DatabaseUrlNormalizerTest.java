package com.lakshya.config;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DatabaseUrlNormalizerTest {
 @Test void convertsNeonConnectionString(){
  var n=DatabaseUrlNormalizer.normalize(
   "postgresql://neondb_owner:p%40ss:w0rd@ep-x-pooler.c-7.ap-southeast-1.aws.neon.tech/neondb?sslmode=require&channel_binding=require");
  assertEquals("jdbc:postgresql://ep-x-pooler.c-7.ap-southeast-1.aws.neon.tech/neondb?sslmode=require",n.url());
  assertEquals("neondb_owner",n.username());
  assertEquals("p@ss:w0rd",n.password());
 }
 @Test void keepsPortAndAcceptsPostgresScheme(){
  var n=DatabaseUrlNormalizer.normalize("postgres://u:p@db.example.com:6543/app");
  assertEquals("jdbc:postgresql://db.example.com:6543/app",n.url());
 }
 @Test void toleratesSpacesAndQuotes(){
  assertEquals("jdbc:postgresql://h/d?sslmode=require",
   DatabaseUrlNormalizer.normalize("  \"jdbc:postgresql://h/d?sslmode=require\"\n").url());
  assertNull(DatabaseUrlNormalizer.normalize(" jdbc:postgresql://h/d ").username());
 }
 @Test void ignoresOtherValues(){
  assertNull(DatabaseUrlNormalizer.normalize("mysql://u:p@h/d"));
  assertNull(DatabaseUrlNormalizer.normalize("not a url"));
 }
}
