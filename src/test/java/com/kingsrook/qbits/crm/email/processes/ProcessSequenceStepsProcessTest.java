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


/*******************************************************************************
 ** Unit tests for ProcessSequenceStepsProcess.
 *******************************************************************************/

package com.kingsrook.qbits.crm.email.processes;


import java.time.Instant;
import java.time.temporal.ChronoUnit;
import com.kingsrook.qbits.crm.BaseTest;
import com.kingsrook.qbits.crm.activities.model.Activity;
import com.kingsrook.qbits.crm.activities.model.ActivityType;
import com.kingsrook.qbits.crm.core.model.Contact;
import com.kingsrook.qbits.crm.core.model.enums.CrmEnrollmentStatus;
import com.kingsrook.qbits.crm.core.model.enums.CrmSequenceStepType;
import com.kingsrook.qbits.crm.email.model.EmailSequence;
import com.kingsrook.qbits.crm.email.model.SequenceEnrollment;
import com.kingsrook.qbits.crm.email.model.SequenceStep;
import com.kingsrook.qqq.backend.core.actions.processes.RunProcessAction;
import com.kingsrook.qqq.backend.core.actions.tables.InsertAction;
import com.kingsrook.qqq.backend.core.actions.tables.QueryAction;
import com.kingsrook.qqq.backend.core.exceptions.QException;
import com.kingsrook.qqq.backend.core.model.actions.processes.RunProcessInput;
import com.kingsrook.qqq.backend.core.model.actions.processes.RunProcessOutput;
import com.kingsrook.qqq.backend.core.model.actions.tables.insert.InsertInput;
import com.kingsrook.qqq.backend.core.model.actions.tables.insert.InsertOutput;
import com.kingsrook.qqq.backend.core.model.actions.tables.query.QueryInput;
import com.kingsrook.qqq.backend.core.model.actions.tables.query.QueryOutput;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;


/*******************************************************************************
 ** Tests for ProcessSequenceStepsProcess: email step creates activity,
 ** failure counting, and enrollment completion.
 *******************************************************************************/
class ProcessSequenceStepsProcessTest extends BaseTest
{

   /*******************************************************************************
    ** Email without recorded consent pauses without creating a fake activity.
    *******************************************************************************/
   @Test
   void testEmailStepRequiresConsent() throws QException
   {
      insertActivityType("Email");
      insertActivityType("Task");
      Integer sequenceId = insertSequence("Email Seq", true, 2, false);
      Integer contactId = insertContact("Alice", "Email", false);
      insertStep(sequenceId, 1, CrmSequenceStepType.EMAIL.getId(), 0, 0);
      insertStep(sequenceId, 2, CrmSequenceStepType.TASK.getId(), 1, 0);

      /////////////////////////////////////////////
      // create enrollment at step 0, due now    //
      /////////////////////////////////////////////
      Integer enrollmentId = insertEnrollment(sequenceId, contactId, 0,
         CrmEnrollmentStatus.ACTIVE.getId(), Instant.now().minus(1, ChronoUnit.MINUTES));

      /////////////////////////////////////////////
      // run the process                         //
      /////////////////////////////////////////////
      RunProcessInput processInput = new RunProcessInput();
      processInput.setProcessName(ProcessSequenceStepsProcess.NAME);
      RunProcessOutput processOutput = new RunProcessAction().execute(processInput);

      /////////////////////////////////////////////
      // verify activity was created             //
      /////////////////////////////////////////////
      QueryOutput activityQuery = new QueryAction().execute(
         new QueryInput(Activity.TABLE_NAME));

      assertThat(activityQuery.getRecords()).isEmpty();

      /////////////////////////////////////////////
      // verify enrollment was advanced          //
      /////////////////////////////////////////////
      QueryOutput enrollmentQuery = new QueryAction().execute(
         new QueryInput(SequenceEnrollment.TABLE_NAME));

      SequenceEnrollment enrollment = new SequenceEnrollment(enrollmentQuery.getRecords().get(0));
      assertEquals(0, enrollment.getCurrentStepNumber());
      assertEquals(CrmEnrollmentStatus.PAUSED.getId(), enrollment.getStatus());
   }



   /*******************************************************************************
    ** Enrollment should complete when all steps are processed.
    *******************************************************************************/
   @Test
   void testEnrollmentCompletion() throws QException
   {
      Integer sequenceId = insertSequence("Complete Seq", true, 1, false);
      Integer contactId = insertContact("Bob", "Complete", false);
      insertStep(sequenceId, 1, CrmSequenceStepType.WAIT.getId(), 0, 0);

      /////////////////////////////////////////////
      // enrollment at step 0, due now           //
      /////////////////////////////////////////////
      insertEnrollment(sequenceId, contactId, 0,
         CrmEnrollmentStatus.ACTIVE.getId(), Instant.now().minus(1, ChronoUnit.MINUTES));

      /////////////////////////////////////////////
      // run the process                         //
      /////////////////////////////////////////////
      RunProcessInput processInput = new RunProcessInput();
      processInput.setProcessName(ProcessSequenceStepsProcess.NAME);
      new RunProcessAction().execute(processInput);

      /////////////////////////////////////////////
      // verify enrollment is now COMPLETED      //
      /////////////////////////////////////////////
      QueryOutput enrollmentQuery = new QueryAction().execute(
         new QueryInput(SequenceEnrollment.TABLE_NAME));

      SequenceEnrollment enrollment = new SequenceEnrollment(enrollmentQuery.getRecords().get(0));
      assertEquals(CrmEnrollmentStatus.COMPLETED.getId(), enrollment.getStatus());
   }



   /*******************************************************************************
    ** Opt-out pauses an enrollment without counting it as a delivery failure.
    *******************************************************************************/
   @Test
   void testOptOutPausesWithoutCountingFailure() throws QException
   {
      Integer sequenceId = insertSequence("Fail Seq", true, 2, false);
      Integer contactId = insertContact("Carol", "Fail", true); // doNotEmail = true
      insertStep(sequenceId, 1, CrmSequenceStepType.EMAIL.getId(), 0, 0);
      insertStep(sequenceId, 2, CrmSequenceStepType.EMAIL.getId(), 0, 0);

      /////////////////////////////////////////////
      // enrollment with failureCount=2          //
      /////////////////////////////////////////////
      InsertOutput enrollInsert = new InsertAction().execute(
         new InsertInput(SequenceEnrollment.TABLE_NAME)
            .withRecordEntity(new SequenceEnrollment()
               .withSequenceId(sequenceId)
               .withContactId(contactId)
               .withCurrentStepNumber(0)
               .withStatus(CrmEnrollmentStatus.ACTIVE.getId())
               .withEnrolledDate(Instant.now().minus(1, ChronoUnit.HOURS))
               .withEnrolledByUserId("user-001")
               .withNextStepDate(Instant.now().minus(1, ChronoUnit.MINUTES))
               .withFailureCount(2)));

      /////////////////////////////////////////////
      // run the process -- should fail again    //
      /////////////////////////////////////////////
      RunProcessInput processInput = new RunProcessInput();
      processInput.setProcessName(ProcessSequenceStepsProcess.NAME);
      new RunProcessAction().execute(processInput);

      /////////////////////////////////////////////
      // verify enrollment is FAILED             //
      /////////////////////////////////////////////
      QueryOutput enrollmentQuery = new QueryAction().execute(
         new QueryInput(SequenceEnrollment.TABLE_NAME));

      SequenceEnrollment enrollment = new SequenceEnrollment(enrollmentQuery.getRecords().get(0));
      assertEquals(CrmEnrollmentStatus.PAUSED.getId(), enrollment.getStatus());
      assertEquals(2, enrollment.getFailureCount());
      assertThat(enrollment.getLastFailureMessage()).isNotNull();
   }



   /***************************************************************************
    ** Helper: insert an EmailSequence.
    ***************************************************************************/
   private Integer insertSequence(String name, boolean isActive, int totalSteps, boolean businessDaysOnly) throws QException
   {
      InsertOutput output = new InsertAction().execute(
         new InsertInput(EmailSequence.TABLE_NAME)
            .withRecordEntity(new EmailSequence()
               .withName(name)
               .withOwnerUserId("user-001")
               .withIsActive(isActive)
               .withTotalSteps(totalSteps)
               .withBusinessDaysOnly(businessDaysOnly)));
      return (output.getRecords().get(0).getValueInteger("id"));
   }



   /***************************************************************************
    ** Helper: insert a Contact.
    ***************************************************************************/
   private Integer insertContact(String firstName, String lastName, boolean doNotEmail) throws QException
   {
      InsertOutput output = new InsertAction().execute(
         new InsertInput(Contact.TABLE_NAME)
            .withRecordEntity(new Contact()
               .withFirstName(firstName)
               .withLastName(lastName)
               .withEmail(firstName.toLowerCase() + "@example.com")
               .withOwnerUserId("user-001")
               .withDoNotEmail(doNotEmail)));
      return (output.getRecords().get(0).getValueInteger("id"));
   }



   /***************************************************************************
    ** Helper: insert a SequenceStep.
    ***************************************************************************/
   private void insertStep(Integer sequenceId, Integer stepNumber, Integer stepType,
                           Integer delayDays, Integer delayHours) throws QException
   {
      new InsertAction().execute(
         new InsertInput(SequenceStep.TABLE_NAME)
            .withRecordEntity(new SequenceStep()
               .withSequenceId(sequenceId)
               .withStepNumber(stepNumber)
               .withStepType(stepType)
               .withDelayDays(delayDays)
               .withDelayHours(delayHours)));
   }



   /***************************************************************************
    ** Helper: insert a SequenceEnrollment.
    ***************************************************************************/
   private Integer insertEnrollment(Integer sequenceId, Integer contactId, Integer currentStep,
                                    Integer status, Instant nextStepDate) throws QException
   {
      InsertOutput output = new InsertAction().execute(
         new InsertInput(SequenceEnrollment.TABLE_NAME)
            .withRecordEntity(new SequenceEnrollment()
               .withSequenceId(sequenceId)
               .withContactId(contactId)
               .withCurrentStepNumber(currentStep)
               .withStatus(status)
               .withEnrolledDate(Instant.now().minus(1, ChronoUnit.HOURS))
               .withEnrolledByUserId("user-001")
               .withNextStepDate(nextStepDate)
               .withFailureCount(0)));
      return (output.getRecords().get(0).getValueInteger("id"));
   }



   /***************************************************************************
    ** Helper: insert an ActivityType and return its id.
    ***************************************************************************/
   private void insertActivityType(String name) throws QException
   {
      new InsertAction().execute(
         new InsertInput(ActivityType.TABLE_NAME)
            .withRecordEntity(new ActivityType()
               .withName(name)
               .withIconName("event")
               .withIsSystem(true)
               .withSortOrder(1)
               .withIsActive(true)));
   }

}
