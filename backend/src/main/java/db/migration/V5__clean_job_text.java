package db.migration;

import com.jobpilot.service.TextCleaner;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;

/**
 * One-off repair: listings imported before TextCleaner existed kept HTML entities ("R&amp;D") and,
 * for Greenhouse, escaped markup ("&lt;p&gt;"). Re-cleans only rows that contain '&' or '<'.
 */
public class V5__clean_job_text extends BaseJavaMigration {
 @Override public void migrate(Context context) throws Exception { repair(context.getConnection()); }

 /** Returns the number of rows changed. Public for the integration test. */
 public static int repair(Connection connection) throws SQLException {
  int changed=0;
  try(PreparedStatement select=connection.prepareStatement(
     "select id,title,company,description from job_listing "
    +"where title like '%&%' or title like '%<%' or company like '%&%' or company like '%<%' "
    +"or description like '%&%' or description like '%<%'");
   PreparedStatement update=connection.prepareStatement(
     "update job_listing set title=?,company=?,description=? where id=?");
   ResultSet rows=select.executeQuery()){
   while(rows.next()){
    String title=rows.getString(2),company=rows.getString(3),description=rows.getString(4);
    String t=cap(TextCleaner.inline(title),250),c=cap(TextCleaner.inline(company),180);
    String d=description==null?null:cap(TextCleaner.html(description),20000);
    // Never blank out required columns if cleaning removed everything.
    if(t.isBlank())t=title;
    if(c.isBlank())c=company;
    if(t.equals(title)&&c.equals(company)&&Objects.equals(d,description))continue;
    update.setString(1,t);update.setString(2,c);update.setString(3,d);update.setLong(4,rows.getLong(1));
    update.addBatch();changed++;
   }
   if(changed>0)update.executeBatch();
  }
  return changed;
 }
 private static String cap(String s,int max){return s.length()>max?s.substring(0,max):s;}
}
