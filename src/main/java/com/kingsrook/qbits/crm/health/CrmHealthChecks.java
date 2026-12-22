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

package com.kingsrook.qbits.crm.health;


import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.kingsrook.qbits.crm.CrmQBitConfig;
import com.kingsrook.qbits.crm.api.CrmReadiness;
import com.kingsrook.qbits.crm.core.model.enums.CrmEnrollmentStatus;
import com.kingsrook.qbits.crm.email.CrmEmailTransport;
import com.kingsrook.qbits.crm.scoring.JobState;
import com.kingsrook.qbits.crm.scoring.processes.CalculateLeadScoresProcess;
import com.kingsrook.qqq.backend.core.actions.tables.QueryAction;
import com.kingsrook.qqq.backend.core.alerts.AlertSeverity;
import com.kingsrook.qqq.backend.core.exceptions.QException;
import com.kingsrook.qqq.backend.core.health.HealthCategory;
import com.kingsrook.qqq.backend.core.health.HealthCheck;
import com.kingsrook.qqq.backend.core.health.HealthCheckInput;
import com.kingsrook.qqq.backend.core.health.HealthCheckKind;
import com.kingsrook.qqq.backend.core.health.HealthCheckMetaData;
import com.kingsrook.qqq.backend.core.health.HealthCheckOutcome;
import com.kingsrook.qqq.backend.core.health.HealthChecksMetaData;
import com.kingsrook.qqq.backend.core.health.HealthDetails;
import com.kingsrook.qqq.backend.core.model.actions.tables.query.QCriteriaOperator;
import com.kingsrook.qqq.backend.core.model.actions.tables.query.QFilterCriteria;
import com.kingsrook.qqq.backend.core.model.actions.tables.query.QFilterOrderBy;
import com.kingsrook.qqq.backend.core.model.actions.tables.query.QQueryFilter;
import com.kingsrook.qqq.backend.core.model.actions.tables.query.QueryInput;
import com.kingsrook.qqq.backend.core.model.data.QRecord;
import com.kingsrook.qqq.backend.core.model.metadata.QInstance;


/*******************************************************************************
 ** CRM checks registered with the core health registry (HealthChecksMetaData).
 ** The core HealthRunner schedules them and runs each one in its own automated
 ** system-user context; no check returns personal values.
 *******************************************************************************/
public class CrmHealthChecks
{
   public static final String EMAIL        = "crm.email";
   public static final String SEQUENCE_LAG = "crm.sequence_lag";
   public static final String LEAD_SCORE   = "crm.lead_score";

   private static final String COMPONENT = "crm";

   private final CrmEmailTransport transport;



   /*******************************************************************************
    ** Use the same readiness decision as actual email delivery.
    *******************************************************************************/
   public CrmHealthChecks(CrmQBitConfig config)
   {
      this(new CrmEmailTransport(config));
   }



   /*******************************************************************************
    ** Allow a host transport adapter.
    *******************************************************************************/
   public CrmHealthChecks(CrmEmailTransport transport)
   {
      this.transport = transport;
   }



   /*******************************************************************************
    ** Register the CRM checks with the instance's core health registry.
    ** Production may run repeatedly; an already registered name is kept.
    *******************************************************************************/
   public static void register(QInstance instance, CrmQBitConfig config)
   {
      new CrmHealthChecks(config).registerWith(instance);
   }



   /*******************************************************************************
    ** Register these checks (with this transport) with the core health registry.
    *******************************************************************************/
   public void registerWith(QInstance instance)
   {
      HealthChecksMetaData registry = HealthChecksMetaData.ofOrWithNew(instance);
      add(registry, EMAIL, "CRM email transport", HealthCategory.EMAIL, 300);
      add(registry, SEQUENCE_LAG, "CRM sequence lag", HealthCategory.JOBS, 300);
      add(registry, LEAD_SCORE, "CRM lead scoring", HealthCategory.JOBS, 900);
   }



   /*******************************************************************************
    ** Run all checks once in the caller's context, without registering anything.
    *******************************************************************************/
   public Map<String, HealthCheckOutcome> run() throws QException
   {
      Map<String, HealthCheckOutcome> outcomes = new LinkedHashMap<>();
      for(String name : List.of(EMAIL, SEQUENCE_LAG, LEAD_SCORE))
      {
         outcomes.put(name, check(name).run(new HealthCheckInput()));
      }
      return (outcomes);
   }



   /*******************************************************************************
    ** The core SPI body for one named check. Failures are reported as UNKNOWN
    ** with a fixed message, so no exception text (or value) leaves the check.
    *******************************************************************************/
   public HealthCheck check(String name)
   {
      return (new HealthCheck()
      {
         /*******************************************************************
          ** Evaluate the named check in the current QContext.
          *******************************************************************/
         @Override
         public HealthCheckOutcome run(HealthCheckInput input)
         {
            try
            {
               return (switch(name)
               {
                  case EMAIL -> email();
                  case SEQUENCE_LAG -> sequenceLag();
                  case LEAD_SCORE -> leadScore();
                  default -> throw (new IllegalArgumentException("Unknown CRM health check"));
               });
            }
            catch(QException | RuntimeException e)
            {
               return (HealthCheckOutcome.unknown("CRM check could not be completed"));
            }
         }
      });
   }



   /*******************************************************************************
    ** Add one check definition unless the name is already registered.
    *******************************************************************************/
   private void add(HealthChecksMetaData registry, String name, String label, HealthCategory category, int intervalSeconds)
   {
      if(registry.getChecks().stream().anyMatch(existing -> name.equals(existing.getName())))
      {
         return;
      }
      registry.withCheck(new HealthCheckMetaData()
         .withName(name)
         .withLabel(label)
         .withComponent(COMPONENT)
         .withCategory(category)
         .withKind(HealthCheckKind.DEPENDENCY)
         .withSeverity(AlertSeverity.WARNING)
         .withIntervalSeconds(intervalSeconds)
         .withTimeoutMs(5000)
         .withCheckInstance(check(name)));
   }



   /*******************************************************************************
    ** An unconfigured transport is unknown, not a claim that email is degraded.
    *******************************************************************************/
   private HealthCheckOutcome email() throws QException
   {
      return (transport.readiness() == CrmReadiness.NOT_CONFIGURED
         ? HealthCheckOutcome.unknown("Email transport not configured").withDetails(new HealthDetails().withValue("configured", false))
         : HealthCheckOutcome.up("Email transport ready"));
   }



   /*******************************************************************************
    ** Query just the oldest active due enrollment.
    *******************************************************************************/
   private HealthCheckOutcome sequenceLag() throws QException
   {
      List<QRecord> rows = new QueryAction().execute(new QueryInput("crm_sequence_enrollment").withFilter(new QQueryFilter()
         .withCriteria(new QFilterCriteria("status", QCriteriaOperator.EQUALS, CrmEnrollmentStatus.ACTIVE.getId()))
         .withCriteria(new QFilterCriteria("nextStepDate", QCriteriaOperator.LESS_THAN, Instant.now().minus(30, ChronoUnit.MINUTES)))
         .withOrderBy(new QFilterOrderBy("nextStepDate")).withLimit(1))).getRecords();
      return (rows.isEmpty()
         ? HealthCheckOutcome.up("No sequence step is more than 30 minutes late")
         : HealthCheckOutcome.degraded("A sequence step is more than 30 minutes late"));
   }



   /*******************************************************************************
    ** No successful score pass, or one more than three hours old, needs attention.
    *******************************************************************************/
   private HealthCheckOutcome leadScore() throws QException
   {
      List<QRecord> rows = new QueryAction().execute(new QueryInput(JobState.TABLE_NAME).withFilter(new QQueryFilter(
         new QFilterCriteria("name", QCriteriaOperator.EQUALS, CalculateLeadScoresProcess.NAME)).withLimit(1))).getRecords();
      Instant last = rows.isEmpty() ? null : rows.getFirst().getValueInstant("lastSuccess");
      return (last == null || last.isBefore(Instant.now().minus(3, ChronoUnit.HOURS))
         ? HealthCheckOutcome.degraded("No lead score pass succeeded in the last 3 hours")
         : HealthCheckOutcome.up("Lead scores are current"));
   }
}
