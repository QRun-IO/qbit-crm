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

package com.kingsrook.qbits.crm.email;


import java.io.Serializable;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import com.kingsrook.qbits.crm.CrmQBitConfig;
import com.kingsrook.qbits.crm.api.CrmReadiness;
import com.kingsrook.qbits.crm.core.model.enums.CrmEmailStatus;
import com.kingsrook.qbits.email.api.EmailApi;
import com.kingsrook.qbits.email.api.EmailApiCategory;
import com.kingsrook.qbits.email.api.EmailApiEffectOutcome;
import com.kingsrook.qbits.email.api.EmailApiRequest;
import com.kingsrook.qqq.backend.core.actions.messaging.SendMessageAction;
import com.kingsrook.qqq.backend.core.context.QContext;
import com.kingsrook.qqq.backend.core.exceptions.QException;
import com.kingsrook.qqq.backend.core.exceptions.QUserFacingException;
import com.kingsrook.qqq.backend.core.model.actions.messaging.Content;
import com.kingsrook.qqq.backend.core.model.actions.messaging.Party;
import com.kingsrook.qqq.backend.core.model.actions.messaging.SendMessageInput;
import com.kingsrook.qqq.backend.core.model.actions.messaging.email.EmailContentRole;
import com.kingsrook.qqq.backend.core.model.actions.messaging.email.EmailPartyRole;


/*******************************************************************************
 ** Only CRM adapter that imports the optional qbit-email public API; otherwise delegates to core messaging.
 *******************************************************************************/
public class CrmEmailTransport
{
   private final CrmQBitConfig config;

   /*******************************************************************************
    ** Configure the transport for this instance. Subclass send for a host/test transport.
    *******************************************************************************/
   public CrmEmailTransport(CrmQBitConfig config)
   {
      this.config = config;
   }

   /*******************************************************************************
    ** Check class presence before linking the optional public API.
    *******************************************************************************/
   private boolean emailInstalled()
   {
      try
      {
         Class.forName("com.kingsrook.qbits.email.api.EmailApi");
         return (EmailApi.isInstalled(QContext.getQInstance()));
      }
      catch(ClassNotFoundException | LinkageError e)
      {
         return (false);
      }
   }

   /*******************************************************************************
    ** Report a usable configured transport. An installed but unready email qbit is not bypassed.
    *******************************************************************************/
   public CrmReadiness readiness() throws QException
   {
      if(emailInstalled())
      {
         return (EmailApi.readiness(QContext.getQInstance(), EmailApiCategory.MARKETING).ready()
            ? CrmReadiness.QBIT_EMAIL : CrmReadiness.NOT_CONFIGURED);
      }
      return (config.getMessagingProviderName() != null && QContext.getQInstance().getMessagingProvider(config.getMessagingProviderName()) != null
         ? CrmReadiness.CORE_MESSAGING : CrmReadiness.NOT_CONFIGURED);
   }

   /*******************************************************************************
    ** Deliver one message, using a stable CRM purpose/id key for the durable email outbox.
    *******************************************************************************/
   public void send(String purpose, String id, Integer contactId, String address, String subject, String body, boolean marketing) throws QException
   {
      deliver(purpose, id, contactId, address, subject, body, marketing);
   }

   /*******************************************************************************
    ** Return the transport result without guessing that queued email was sent.
    *******************************************************************************/
   private Delivery deliver(String purpose, String id, Integer contactId, String address, String subject, String body, boolean marketing) throws QException
   {
      if(emailInstalled())
      {
         String key = "crm:" + purpose + ":" + id;
         EmailApiRequest request = new EmailApiRequest().withTo(address).withSubject(subject).withMarkdownBody(body)
            .withCategory(marketing ? EmailApiCategory.MARKETING : EmailApiCategory.TRANSACTIONAL)
            .withLinkedRecord("crm_contact", contactId).withSender("crm", purpose).withIdempotencyKey(key);
         if(config.getEmailBrandName() != null && !config.getEmailBrandName().isBlank())
         {
            request.withBrandName(config.getEmailBrandName());
         }
         if(config.getFromAddress() != null && !config.getFromAddress().isBlank())
         {
            request.withFrom(config.getFromAddress());
         }
         if(config.getReplyToAddress() != null && !config.getReplyToAddress().isBlank())
         {
            request.withReplyTo(config.getReplyToAddress());
         }
         var result = EmailApi.sendOnce(request, key);
         if(result.outcome() == EmailApiEffectOutcome.REFUSED)
         {
            throw (new QUserFacingException("The email service could not accept this message."));
         }
         var message = result.message();
         return (message == null ? new Delivery(null, CrmEmailStatus.QUEUED, null, null, null, null, null)
            : new Delivery(String.valueOf(message.id()), status(message.status()), message.sentDate(), message.deliveredDate(), null, null, null));
      }
      if(readiness() != CrmReadiness.CORE_MESSAGING)
      {
         throw (new QUserFacingException("CRM email is not configured. Install qbit-email or configure a messaging provider."));
      }
      new SendMessageAction().execute(new SendMessageInput().withMessagingProviderName(config.getMessagingProviderName())
         .withTo(new Party().withAddress(address).withRole(EmailPartyRole.TO)).withSubject(subject)
         .withContent(new Content().withBody(body).withContentRole(EmailContentRole.TEXT)));
      return (new Delivery(null, CrmEmailStatus.SENT, Instant.now(), null, null, null, null));
   }

   /*******************************************************************************
    ** Shared storage/rendering is explicitly enabled only after host migration.
    *******************************************************************************/
   public boolean usesSharedTemplates()
   {
      return (config.getSharedEmailTemplates());
   }

   /*******************************************************************************
    ** Only declared inputs are computed and passed to the email-owned renderer.
    *******************************************************************************/
   public Set<String> templateVariableNames(Integer templateId) throws QException
   {
      return (EmailApi.templateVariableNames(templateId));
   }

   /*******************************************************************************
    ** Keep optional email API types behind this adapter boundary.
    *******************************************************************************/
   public record TemplateDelivery(String subject, Delivery delivery)
   {
   }

   /*******************************************************************************
    ** Checked selection, then native outbox rendering retains all send policies.
    *******************************************************************************/
   public TemplateDelivery sendTemplateMessage(String purpose, String id, Integer contactId, String address, Integer templateId,
                                               String subject, String body, boolean marketing, Map<String, Serializable> variables) throws QException
   {
      if(!emailInstalled())
      {
         throw (new QUserFacingException("Shared CRM templates require qbit-email"));
      }
      String key = "crm:" + purpose + ":" + id;
      EmailApiRequest request = new EmailApiRequest().withTo(address)
         .withCategory(marketing ? EmailApiCategory.MARKETING : EmailApiCategory.TRANSACTIONAL)
         .withSubject(subject == null || subject.isBlank() ? null : subject)
         .withMarkdownBody(body == null || body.isBlank() ? null : body)
         .withLinkedRecord("crm_contact", contactId).withSender("crm", purpose).withIdempotencyKey(key);
      variables.forEach(request::withVariable);
      var checked = EmailApi.sendTemplateOnce(templateId, request, key);
      var result = checked.effect();
      if(result.outcome() == EmailApiEffectOutcome.REFUSED)
      {
         throw (new QUserFacingException("The email service could not accept this template message."));
      }
      var message = result.message();
      Delivery delivery = message == null ? new Delivery(null, CrmEmailStatus.QUEUED, null, null, null, null, null)
         : new Delivery(String.valueOf(message.id()), status(message.status()), message.sentDate(), message.deliveredDate(), null, null, null);
      return (new TemplateDelivery(checked.subject(), delivery));
   }

   /*******************************************************************************
    ** CRM-owned delivery snapshot; optional email types never escape this adapter.
    *******************************************************************************/
   public record Delivery(String messageId, CrmEmailStatus status, Instant sentDate, Instant deliveredDate,
                          Instant openedDate, Instant clickedDate, Instant bouncedDate)
   {
   }

   /*******************************************************************************
    ** Send and return the actual outbox state, or the successful core send state.
    *******************************************************************************/
   public Delivery sendMessage(String purpose, String id, Integer contactId, String address, String subject, String body, boolean marketing) throws QException
   {
      send(purpose, id, contactId, address, subject, body, marketing);
      return (lookup("crm:" + purpose + ":" + id).orElseGet(() ->
         new Delivery(null, CrmEmailStatus.SENT, Instant.now(), null, null, null, null)));
   }

   /*******************************************************************************
    ** Read delivery through the published API only. RC.3 exposes sent/delivered dates.
    *******************************************************************************/
   public Optional<Delivery> lookup(String key) throws QException
   {
      if(!emailInstalled() || key == null)
      {
         return (Optional.empty());
      }
      return (EmailApi.getMessageByIdempotencyKey(key).map(message -> new Delivery(String.valueOf(message.id()),
         status(message.status()), message.sentDate(), message.deliveredDate(), null, null, null)));
   }

   /*******************************************************************************
    ** Propagate MARKETING opt-out suppression to qbit-email when installed.
    *******************************************************************************/
   public void suppressMarketing(String address, String reason) throws QException
   {
      if(address == null || address.isBlank() || !emailInstalled())
      {
         return;
      }
      try
      {
         java.lang.reflect.Method suppress = EmailApi.class.getMethod("suppress", String.class, EmailApiCategory.class, String.class);
         suppress.invoke(null, address, EmailApiCategory.MARKETING, reason);
      }
      catch(NoSuchMethodException e)
      {
         // Older qbit-email release without programmatic suppression API.
      }
      catch(java.lang.reflect.InvocationTargetException e)
      {
         if(e.getCause() instanceof QException qe)
         {
            throw (qe);
         }
      }
      catch(IllegalAccessException ignored)
      {
         // Ignored for optional API compatibility.
      }
   }

   /*******************************************************************************
    ** Clear prior UNSUBSCRIBE MARKETING suppression on fresh explicit opt-in.
    *******************************************************************************/
   public void clearMarketingSuppression(String address) throws QException
   {
      if(address == null || address.isBlank() || !emailInstalled())
      {
         return;
      }
      try
      {
         java.lang.reflect.Method clear = EmailApi.class.getMethod("clearSuppression", String.class, EmailApiCategory.class);
         clear.invoke(null, address, EmailApiCategory.MARKETING);
      }
      catch(NoSuchMethodException e)
      {
         // Older qbit-email release without programmatic suppression API.
      }
      catch(java.lang.reflect.InvocationTargetException e)
      {
         if(e.getCause() instanceof QException qe)
         {
            throw (qe);
         }
      }
      catch(IllegalAccessException ignored)
      {
         // Ignored for optional API compatibility.
      }
   }

   /*******************************************************************************
    ** Preserve known delivery states and leave unknown/pending states eligible for sync.
    *******************************************************************************/
   private CrmEmailStatus status(String status)
   {
      try
      {
         return (CrmEmailStatus.valueOf(status));
      }
      catch(IllegalArgumentException | NullPointerException e)
      {
         return (CrmEmailStatus.QUEUED);
      }
   }
}
