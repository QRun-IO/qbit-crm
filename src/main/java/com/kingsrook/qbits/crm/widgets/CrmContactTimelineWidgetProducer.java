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
 ** MetaData producer for the CRM Contact Timeline widget.
 **
 ** Provides a standard table of activities, messages, web leads and consent for
 ** the contact selected by the record screen id parameter.
 *******************************************************************************/

package com.kingsrook.qbits.crm.widgets;


import com.kingsrook.qbits.crm.security.CrmPermissions;
import com.kingsrook.qqq.backend.core.exceptions.QException;
import com.kingsrook.qqq.backend.core.model.dashboard.widgets.WidgetType;
import com.kingsrook.qqq.backend.core.model.metadata.MetaDataProducer;
import com.kingsrook.qqq.backend.core.model.metadata.QInstance;
import com.kingsrook.qqq.backend.core.model.metadata.code.QCodeReference;
import com.kingsrook.qqq.backend.core.model.metadata.dashboard.QWidgetMetaData;
import com.kingsrook.qqq.backend.core.model.metadata.layout.QIcon;


/*******************************************************************************
 ** Produces metadata for the crm_contact_timeline widget (TABLE type).
 *******************************************************************************/
public class CrmContactTimelineWidgetProducer extends MetaDataProducer<QWidgetMetaData>
{
   public static final String NAME = "crm_contact_timeline";



   /*******************************************************************************
    **
    *******************************************************************************/
   @Override
   public QWidgetMetaData produce(QInstance qInstance) throws QException
   {
      return new QWidgetMetaData()
         .withName(NAME)
         .withType(WidgetType.TABLE.getType())
         .withGridColumns(12)
         .withPermissionRules(CrmPermissions.hasAccessRules(CrmPermissions.BASE))
         .withIsCard(true)
         .withLabel("Contact Timeline")
         .withTooltip("Chronological activity timeline for this contact")
         .withShowReloadButton(true)
         .withIcon("topRightInsideCard", new QIcon("timeline"))
         .withCodeReference(new QCodeReference(CrmContactTimelineRenderer.class));
   }

}
