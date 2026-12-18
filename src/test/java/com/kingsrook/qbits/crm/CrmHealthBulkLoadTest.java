/*
 * Copyright (c) 2021-2026 Kingsrook, LLC
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * QQQ - Low-code Application Framework for Engineers.
 * Copyright (C) 2021-2026.  Kingsrook, LLC
 * 651 N Broad St Ste 205 # 6917 | Middletown DE 19709 | United States
 * contact@kingsrook.com
 * https://github.com/Kingsrook/
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.kingsrook.qbits.crm;


import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kingsrook.qbits.crm.api.CrmReadiness;
import com.kingsrook.qbits.crm.bulkload.CrmBulkLoadProfiles;
import com.kingsrook.qbits.crm.core.model.enums.CrmEnrollmentStatus;
import com.kingsrook.qbits.crm.email.CrmEmailTransport;
import com.kingsrook.qbits.crm.health.CrmHealthChecks;
import com.kingsrook.qbits.crm.scoring.processes.CalculateLeadScoresProcess;
import com.kingsrook.qqq.backend.core.actions.tables.QueryAction;
import com.kingsrook.qqq.backend.core.context.QContext;
import com.kingsrook.qqq.backend.core.health.HealthCheckInput;
import com.kingsrook.qqq.backend.core.health.HealthCheckMetaData;
import com.kingsrook.qqq.backend.core.health.HealthChecksMetaData;
import com.kingsrook.qqq.backend.core.health.HealthStatus;
import com.kingsrook.qqq.backend.core.model.actions.tables.query.QueryInput;
import com.kingsrook.qqq.backend.core.model.data.QRecord;
import com.kingsrook.qqq.backend.core.model.metadata.QAuthenticationType;
import com.kingsrook.qqq.backend.core.model.metadata.QInstance;
import com.kingsrook.qqq.backend.core.model.metadata.authentication.QAuthenticationMetaData;
import com.kingsrook.qqq.backend.core.model.metadata.code.QCodeReference;
import com.kingsrook.qqq.backend.core.model.metadata.tables.TablesPossibleValueSourceMetaDataProvider;
import com.kingsrook.qqq.backend.core.model.savedbulkloadprofiles.SavedBulkLoadProfileMetaDataProvider;
import com.kingsrook.qqq.backend.core.model.session.QSystemUserSession;
import com.kingsrook.qqq.backend.core.processes.implementations.bulk.insert.model.BulkLoadProfile;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;


/*******************************************************************************
 ** Maintenance health thresholds and host-owned bulk-load profile seeding.
 *******************************************************************************/
class CrmHealthBulkLoadTest extends BaseTest
{
   /*******************************************************************************
    ** No transport or score run needs attention; the producer registered the
    ** same checks with the core health registry.
    *******************************************************************************/
   @Test
   void noTransportOrScoreRunNeedsAttention() throws Exception
   {
      var checks = new CrmHealthChecks(new CrmQBitConfig());
      var results = checks.run();
      assertThat(results.get(CrmHealthChecks.EMAIL).getStatus()).isEqualTo(HealthStatus.UNKNOWN);
      assertThat(results.get(CrmHealthChecks.EMAIL).getDetails().getValues()).containsEntry("configured", false);
      assertThat(results.get(CrmHealthChecks.LEAD_SCORE).getStatus()).isEqualTo(HealthStatus.DEGRADED);
      assertThat(results.get(CrmHealthChecks.SEQUENCE_LAG).getStatus()).isEqualTo(HealthStatus.UP);
      for(HealthCheckMetaData registered : crmChecks(QContext.getQInstance()))
      {
         var outcome = registered.getCheckInstance().run(new HealthCheckInput());
         assertThat(outcome.getStatus()).isEqualTo(results.get(registered.getName()).getStatus());
         if(CrmHealthChecks.EMAIL.equals(registered.getName()))
         {
            assertThat(outcome.getDetails().getValues()).containsEntry("configured", false);
         }
      }
   }


   /*******************************************************************************
    ** The producer registers exactly the three CRM checks as valid core
    ** definitions, and re-registration does not duplicate them.
    *******************************************************************************/
   @Test
   void producerRegistersCoreHealthChecks()
   {
      QInstance instance = QContext.getQInstance();
      assertThat(crmChecks(instance)).extracting(HealthCheckMetaData::getName)
         .containsExactlyInAnyOrder(CrmHealthChecks.EMAIL, CrmHealthChecks.SEQUENCE_LAG, CrmHealthChecks.LEAD_SCORE);
      assertThat(crmChecks(instance)).allSatisfy(check ->
      {
         assertThat(check.getCheckInstance()).isNotNull();
         assertThat(check.getTimeoutMs()).isLessThan(check.getIntervalSeconds() * 1000);
      });
      CrmHealthChecks.register(instance, new CrmQBitConfig());
      assertThat(crmChecks(instance)).hasSize(3);
   }


   /*******************************************************************************
    ** Healthy then late jobs.
    *******************************************************************************/
   @Test
   void healthyThenLateJobs() throws Exception
   {
      CrmEmailTransport transport = new CrmEmailTransport(new CrmQBitConfig())
      {
         @Override
         public CrmReadiness readiness()
         {
            return (CrmReadiness.CORE_MESSAGING);
         }
      };
      CrmHealthChecks checks = new CrmHealthChecks(transport);
      P4TestSupport.seed("crm_job_state", new QRecord().withValue("id", 1).withValue("name", CalculateLeadScoresProcess.NAME)
         .withValue("lastSuccess", Instant.now().minus(2, ChronoUnit.HOURS)));
      P4TestSupport.seed("crm_sequence_enrollment", new QRecord().withValue("id", 1).withValue("status", CrmEnrollmentStatus.ACTIVE.getId())
         .withValue("nextStepDate", Instant.now().minus(29, ChronoUnit.MINUTES)),
         new QRecord().withValue("id", 2).withValue("status", CrmEnrollmentStatus.UNENROLLED.getId())
            .withValue("nextStepDate", Instant.now().minus(2, ChronoUnit.DAYS)));
      assertThat(checks.run().values()).allMatch(result -> result.getStatus() == HealthStatus.UP);
      com.kingsrook.qbits.crm.core.CrmRecords.update("crm_job_state", new QRecord().withValue("id", 1)
         .withValue("lastSuccess", Instant.now().minus(181, ChronoUnit.MINUTES)));
      com.kingsrook.qbits.crm.core.CrmRecords.update("crm_sequence_enrollment", new QRecord().withValue("id", 1)
         .withValue("nextStepDate", Instant.now().minus(31, ChronoUnit.MINUTES)));
      assertThat(checks.run().get(CrmHealthChecks.SEQUENCE_LAG).getStatus()).isEqualTo(HealthStatus.DEGRADED);
      assertThat(checks.run().get(CrmHealthChecks.LEAD_SCORE).getStatus()).isEqualTo(HealthStatus.DEGRADED);
   }


   /*******************************************************************************
    ** Health failure reports unknown.
    *******************************************************************************/
   @Test
   void healthFailureReportsUnknown() throws Exception
   {
      CrmHealthChecks checks = new CrmHealthChecks(new CrmEmailTransport(new CrmQBitConfig())
      {
         @Override
         public CrmReadiness readiness()
         {
            throw (new IllegalStateException("unavailable"));
         }
      });
      assertThat(checks.check(CrmHealthChecks.EMAIL).run(new HealthCheckInput()).getStatus()).isEqualTo(HealthStatus.UNKNOWN);
   }


   /*******************************************************************************
    ** Profiles are optional idempotent and valid core mappings.
    *******************************************************************************/
   @Test
   void profilesAreOptionalIdempotentAndValidCoreMappings() throws Exception
   {
      CrmBulkLoadProfiles.ensure();
      assertThat(QContext.getQInstance().getTable("savedBulkLoadProfile")).isNull();
      var table = new SavedBulkLoadProfileMetaDataProvider().defineSavedBulkLoadProfileTable(BACKEND_NAME, ignored ->
      {
         // Host has no additional backend details.
      });
      QInstance instance = QContext.getQInstance();
      instance.addPossibleValueSource(TablesPossibleValueSourceMetaDataProvider.defineTablesPossibleValueSource(instance));
      instance.addTable(table);
      CrmBulkLoadProfiles.ensure();
      CrmBulkLoadProfiles.ensure();
      var rows = new QueryAction().execute(new QueryInput("savedBulkLoadProfile").withShouldTranslatePossibleValues(true)).getRecords();
      assertThat(rows).hasSize(3);
      for(QRecord row : rows)
      {
         var targetTable = instance.getTable(row.getValueString("tableName"));
         assertThat(row.getDisplayValue("tableName")).isNotBlank().isEqualTo(targetTable.getLabel());
         BulkLoadProfile profile = new ObjectMapper().readValue(row.getValueString("mappingJson"), BulkLoadProfile.class);
         assertThat(profile.getHasHeaderRow()).isTrue();
         assertThat(profile.getLayout()).isEqualTo("FLAT");
         assertThat(profile.getFieldList()).isNotEmpty();
         profile.getFieldList().forEach(field -> assertThat(targetTable.getField(field.getFieldName())).isNotNull());
         if(row.getValueString("tableName").equals("crm_contact"))
         {
            assertThat(profile.getFieldList().stream().map(field -> field.getHeaderName())).containsExactlyElementsOf(
               List.of("First Name", "Last Name", "Email", "Phone", "Company", "Job Title"));
         }
      }
      QRecord first = rows.getFirst();
      com.kingsrook.qbits.crm.core.CrmRecords.update("savedBulkLoadProfile", new QRecord().withValue("id", first.getValue("id"))
         .withValue("mappingJson", "{\"hostEdited\":true}"));
      CrmBulkLoadProfiles.ensure();
      assertThat(com.kingsrook.qqq.backend.core.actions.tables.GetAction.execute("savedBulkLoadProfile", first.getValue("id"))
         .getValueString("mappingJson")).contains("hostEdited");
   }

   /*******************************************************************************
    ** The core HealthRunner runs each check on a worker thread with no caller
    ** QContext, as a QSystemUserSession. A registered CRM check must succeed that
    ** way on a host whose authentication rejects tokenless sessions (OAuth2, Auth0).
    *******************************************************************************/
   @Test
   void registeredChecksRunAsCoreSystemUserOnTokenRequiredHost() throws Exception
   {
      var instance = QContext.getQInstance();
      instance.withInstanceDefaultAuthentication(new QAuthenticationMetaData()
         .withName("token-required")
         .withType(QAuthenticationType.MOCK)
         .withModuleCodeReference(new QCodeReference(TokenRequiredAuthenticationModule.class)));
      HealthCheckMetaData sequenceLag = crmChecks(instance).stream()
         .filter(check -> CrmHealthChecks.SEQUENCE_LAG.equals(check.getName())).findFirst().orElseThrow();
      var status = java.util.concurrent.CompletableFuture.supplyAsync(() ->
      {
         assertThat(QContext.getQInstance()).isNull();
         QContext.init(instance, new QSystemUserSession(instance));
         try
         {
            return (sequenceLag.getCheckInstance().run(new HealthCheckInput().withQInstance(instance)).getStatus());
         }
         catch(Exception e)
         {
            throw (new AssertionError(e));
         }
         finally
         {
            QContext.clear();
         }
      }).get();
      assertThat(status).isEqualTo(HealthStatus.UP);
      assertThat(QContext.getQInstance()).isSameAs(instance);
   }



   /*******************************************************************************
    ** The CRM definitions in the core health registry.
    *******************************************************************************/
   private static List<HealthCheckMetaData> crmChecks(QInstance instance)
   {
      return (HealthChecksMetaData.ofOrWithNew(instance).getChecks().stream()
         .filter(check -> "crm".equals(check.getComponent())).toList());
   }

}
