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
 ** QRecord Entity for ConsentRecord table
 *******************************************************************************/

package com.kingsrook.qbits.crm.core.model;


import java.time.Instant;
import java.util.List;
import java.util.Set;
import com.kingsrook.qbits.crm.core.model.enums.CrmConsentStatus;
import com.kingsrook.qbits.crm.core.model.enums.CrmConsentType;
import com.kingsrook.qbits.crm.core.model.enums.CrmLegalBasis;
import com.kingsrook.qbits.crm.privacy.CrmPersonalData.ErasureFlag;
import com.kingsrook.qqq.backend.core.actions.ai.AiFieldMetaData;
import com.kingsrook.qqq.backend.core.actions.customizers.AbstractPreDeleteCustomizer;
import com.kingsrook.qqq.backend.core.actions.customizers.AbstractPreUpdateCustomizer;
import com.kingsrook.qqq.backend.core.actions.customizers.TableCustomizers;
import com.kingsrook.qqq.backend.core.exceptions.QException;
import com.kingsrook.qqq.backend.core.exceptions.QUserFacingException;
import com.kingsrook.qqq.backend.core.model.data.QField;
import com.kingsrook.qqq.backend.core.model.data.QRecord;
import com.kingsrook.qqq.backend.core.model.data.QRecordEntity;
import com.kingsrook.qqq.backend.core.model.metadata.QInstance;
import com.kingsrook.qqq.backend.core.model.metadata.code.QCodeReference;
import com.kingsrook.qqq.backend.core.model.metadata.fields.ValueTooLongBehavior;
import com.kingsrook.qqq.backend.core.model.metadata.layout.QIcon;
import com.kingsrook.qqq.backend.core.model.metadata.producers.MetaDataCustomizerInterface;
import com.kingsrook.qqq.backend.core.model.metadata.producers.annotations.QMetaDataProducingEntity;
import com.kingsrook.qqq.backend.core.model.metadata.security.DataClassification;
import com.kingsrook.qqq.backend.core.model.metadata.tables.QTableMetaData;
import com.kingsrook.qqq.backend.core.model.metadata.tables.SectionFactory;


/*******************************************************************************
 ** QRecord Entity for ConsentRecord table -- GDPR/CAN-SPAM consent tracking.
 ** Append-only: new consent states are recorded as new rows.
 *******************************************************************************/
@QMetaDataProducingEntity(
   produceTableMetaData = true,
   tableMetaDataCustomizer = ConsentRecord.TableMetaDataCustomizer.class
)
public class ConsentRecord extends QRecordEntity
{
   public static final String TABLE_NAME = "crm_consent_record";



   /***************************************************************************
    ** TableMetaDataCustomizer -- sets icon, record label, sections, and
    ** registers PRE_UPDATE and PRE_DELETE customizers to enforce immutability.
    ***************************************************************************/
   public static class TableMetaDataCustomizer implements MetaDataCustomizerInterface<QTableMetaData>
   {

      /***************************************************************************
       **
       ***************************************************************************/
      @Override
      public QTableMetaData customizeMetaData(QInstance qInstance, QTableMetaData table) throws QException
      {
         table
            .withIcon(new QIcon().withName("verified_user"))
            .withRecordLabelFormat("Consent %s - %s")
            .withRecordLabelFields("contactId", "consentType")
            .withSection(SectionFactory.defaultT1("id", "contactId", "consentType", "status"))
            .withSection(SectionFactory.defaultT2("legalBasis", "source", "consentDate", "expiryDate", "consentText", "evidenceFormSubmissionId"))
            .withSection(SectionFactory.defaultT3("createDate"));

         ///////////////////////////////////////////////////////////////////////////
         // register PRE_UPDATE and PRE_DELETE customizers to enforce immutability //
         ///////////////////////////////////////////////////////////////////////////
         table.withCustomizer(TableCustomizers.PRE_UPDATE_RECORD, new QCodeReference(PreventUpdateCustomizer.class));
         table.withCustomizer(TableCustomizers.PRE_DELETE_RECORD, new QCodeReference(PreventDeleteCustomizer.class));

         table.getField("consentText").withSupplementalMetaData(new AiFieldMetaData().withClassification(DataClassification.PII));

         return (table);
      }
   }



   /***************************************************************************
    ** PRE_UPDATE customizer that rejects all update attempts on consent records.
    ***************************************************************************/
   public static class PreventUpdateCustomizer extends AbstractPreUpdateCustomizer
   {
      /***************************************************************************
       **
       ***************************************************************************/
      @Override
      public List<QRecord> apply(List<QRecord> records) throws QException
      {
         if(updateInput != null && updateInput.hasFlag(ErasureFlag.REDACT_CONSENT)
            && records.stream().allMatch(row -> Set.of("id", "consentText").containsAll(row.getValues().keySet())
               && "erased".equals(row.getValueString("consentText"))))
         {
            return (records);
         }
         throw new QUserFacingException("Consent records cannot be modified or deleted");
      }
   }



   /***************************************************************************
    ** PRE_DELETE customizer that rejects all delete attempts on consent records.
    ***************************************************************************/
   public static class PreventDeleteCustomizer extends AbstractPreDeleteCustomizer
   {
      /***************************************************************************
       **
       ***************************************************************************/
      @Override
      public List<QRecord> apply(List<QRecord> records) throws QException
      {
         throw new QUserFacingException("Consent records cannot be modified or deleted");
      }
   }



   @QField()
   private String consentText;

   @QField(possibleValueSourceName = FormSubmission.TABLE_NAME)
   private Integer evidenceFormSubmissionId;

   @QField(isEditable = false, isPrimaryKey = true)
   private Integer id;

   @QField(isRequired = true, possibleValueSourceName = Contact.TABLE_NAME)
   private Integer contactId;

   @QField(isRequired = true, possibleValueSourceName = CrmConsentType.NAME)
   private Integer consentType;

   @QField(isRequired = true, possibleValueSourceName = CrmConsentStatus.NAME)
   private Integer status;

   @QField(possibleValueSourceName = CrmLegalBasis.NAME)
   private Integer legalBasis;

   @QField(maxLength = 250, valueTooLongBehavior = ValueTooLongBehavior.ERROR)
   private String source;

   @QField(isRequired = true)
   private Instant consentDate;

   @QField()
   private Instant expiryDate;

   @QField(isEditable = false)
   private Instant createDate;



   /*******************************************************************************
    ** Default constructor
    *******************************************************************************/
   public ConsentRecord()
   {
   }



   /*******************************************************************************
    ** Constructor that takes a QRecord
    *******************************************************************************/
   public ConsentRecord(QRecord record)
   {
      populateFromQRecord(record);
   }



   /*******************************************************************************
    ** Getter for id
    *******************************************************************************/
   public Integer getId()
   {
      return (this.id);
   }



   /*******************************************************************************
    ** Setter for id
    *******************************************************************************/
   public void setId(Integer id)
   {
      this.id = id;
   }



   /*******************************************************************************
    ** Fluent setter for id
    *******************************************************************************/
   public ConsentRecord withId(Integer id)
   {
      this.id = id;
      return (this);
   }



   /*******************************************************************************
    ** Getter for contactId
    *******************************************************************************/
   public Integer getContactId()
   {
      return (this.contactId);
   }



   /*******************************************************************************
    ** Setter for contactId
    *******************************************************************************/
   public void setContactId(Integer contactId)
   {
      this.contactId = contactId;
   }



   /*******************************************************************************
    ** Fluent setter for contactId
    *******************************************************************************/
   public ConsentRecord withContactId(Integer contactId)
   {
      this.contactId = contactId;
      return (this);
   }



   /*******************************************************************************
    ** Getter for consentType
    *******************************************************************************/
   public Integer getConsentType()
   {
      return (this.consentType);
   }



   /*******************************************************************************
    ** Setter for consentType
    *******************************************************************************/
   public void setConsentType(Integer consentType)
   {
      this.consentType = consentType;
   }



   /*******************************************************************************
    ** Fluent setter for consentType
    *******************************************************************************/
   public ConsentRecord withConsentType(Integer consentType)
   {
      this.consentType = consentType;
      return (this);
   }



   /*******************************************************************************
    ** Getter for status
    *******************************************************************************/
   public Integer getStatus()
   {
      return (this.status);
   }



   /*******************************************************************************
    ** Setter for status
    *******************************************************************************/
   public void setStatus(Integer status)
   {
      this.status = status;
   }



   /*******************************************************************************
    ** Fluent setter for status
    *******************************************************************************/
   public ConsentRecord withStatus(Integer status)
   {
      this.status = status;
      return (this);
   }



   /*******************************************************************************
    ** Getter for legalBasis
    *******************************************************************************/
   public Integer getLegalBasis()
   {
      return (this.legalBasis);
   }



   /*******************************************************************************
    ** Setter for legalBasis
    *******************************************************************************/
   public void setLegalBasis(Integer legalBasis)
   {
      this.legalBasis = legalBasis;
   }



   /*******************************************************************************
    ** Fluent setter for legalBasis
    *******************************************************************************/
   public ConsentRecord withLegalBasis(Integer legalBasis)
   {
      this.legalBasis = legalBasis;
      return (this);
   }



   /*******************************************************************************
    ** Getter for source
    *******************************************************************************/
   public String getSource()
   {
      return (this.source);
   }



   /*******************************************************************************
    ** Setter for source
    *******************************************************************************/
   public void setSource(String source)
   {
      this.source = source;
   }



   /*******************************************************************************
    ** Fluent setter for source
    *******************************************************************************/
   public ConsentRecord withSource(String source)
   {
      this.source = source;
      return (this);
   }



   /*******************************************************************************
    ** Getter for consentDate
    *******************************************************************************/
   public Instant getConsentDate()
   {
      return (this.consentDate);
   }



   /*******************************************************************************
    ** Setter for consentDate
    *******************************************************************************/
   public void setConsentDate(Instant consentDate)
   {
      this.consentDate = consentDate;
   }



   /*******************************************************************************
    ** Fluent setter for consentDate
    *******************************************************************************/
   public ConsentRecord withConsentDate(Instant consentDate)
   {
      this.consentDate = consentDate;
      return (this);
   }



   /*******************************************************************************
    ** Getter for expiryDate
    *******************************************************************************/
   public Instant getExpiryDate()
   {
      return (this.expiryDate);
   }



   /*******************************************************************************
    ** Setter for expiryDate
    *******************************************************************************/
   public void setExpiryDate(Instant expiryDate)
   {
      this.expiryDate = expiryDate;
   }



   /*******************************************************************************
    ** Fluent setter for expiryDate
    *******************************************************************************/
   public ConsentRecord withExpiryDate(Instant expiryDate)
   {
      this.expiryDate = expiryDate;
      return (this);
   }



   /*******************************************************************************
    ** Getter for createDate
    *******************************************************************************/
   public Instant getCreateDate()
   {
      return (this.createDate);
   }



   /*******************************************************************************
    ** Setter for createDate
    *******************************************************************************/
   public void setCreateDate(Instant createDate)
   {
      this.createDate = createDate;
   }



   /*******************************************************************************
    ** Fluent setter for createDate
    *******************************************************************************/
   public ConsentRecord withCreateDate(Instant createDate)
   {
      this.createDate = createDate;
      return (this);
   }



   /*******************************************************************************
    ** Getter for consentText
    *******************************************************************************/
   public String getConsentText()
   {
      return (this.consentText);
   }


   /*******************************************************************************
    ** Setter for consentText
    *******************************************************************************/
   public void setConsentText(String consentText)
   {
      this.consentText = consentText;
   }


   /*******************************************************************************
    ** Fluent setter for consentText
    *******************************************************************************/
   public ConsentRecord withConsentText(String consentText)
   {
      this.consentText = consentText;
      return (this);
   }


   /*******************************************************************************
    ** Getter for evidenceFormSubmissionId
    *******************************************************************************/
   public Integer getEvidenceFormSubmissionId()
   {
      return (this.evidenceFormSubmissionId);
   }


   /*******************************************************************************
    ** Setter for evidenceFormSubmissionId
    *******************************************************************************/
   public void setEvidenceFormSubmissionId(Integer evidenceFormSubmissionId)
   {
      this.evidenceFormSubmissionId = evidenceFormSubmissionId;
   }


   /*******************************************************************************
    ** Fluent setter for evidenceFormSubmissionId
    *******************************************************************************/
   public ConsentRecord withEvidenceFormSubmissionId(Integer evidenceFormSubmissionId)
   {
      this.evidenceFormSubmissionId = evidenceFormSubmissionId;
      return (this);
   }

}
