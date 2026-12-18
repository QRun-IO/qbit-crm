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

package com.kingsrook.qbits.crm.webhook;


import com.kingsrook.qbits.crm.api.CrmApi;
import com.kingsrook.qbits.crm.api.CrmIntakeApi;
import com.kingsrook.qbits.crm.security.CrmTokens;
import com.kingsrook.qqq.backend.core.context.CapturedContext;
import com.kingsrook.qqq.backend.core.context.QContext;
import com.kingsrook.qqq.backend.core.exceptions.QUserFacingException;
import com.kingsrook.qqq.backend.core.model.metadata.QInstance;
import com.kingsrook.qqq.backend.core.model.metadata.code.QCodeReference;
import com.kingsrook.qqq.backend.core.model.session.QSystemUserSession;
import com.kingsrook.qqq.backend.core.utils.CollectionUtils;
import com.kingsrook.qqq.middleware.javalin.QJavalinMetaData;
import com.kingsrook.qqq.middleware.javalin.QJavalinRouteProviderInterface;
import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;


/*******************************************************************************
 ** Signed machine routes outside the UI API. GET never mutates records, and pages never display personal data or tokens.
 *******************************************************************************/
public class CrmHookRouteProvider implements QJavalinRouteProviderInterface
{
   private QInstance instance;

   /*******************************************************************************
    ** Register once when the host has Javalin middleware.
    *******************************************************************************/
   public static void register(QInstance instance)
   {
      QJavalinMetaData metadata = QJavalinMetaData.ofOrWithNew(instance);
      if(CollectionUtils.nonNullList(metadata.getAdditionalRouteProviderReferences()).stream()
         .noneMatch(reference -> reference != null && CrmHookRouteProvider.class.getName().equals(reference.getName())))
      {
         metadata.withAdditionalRouteProviderReference(new QCodeReference(CrmHookRouteProvider.class));
      }
   }

   @Override
   public void setQInstance(QInstance instance)
   {
      this.instance = instance;
   }

   @Override
   public void acceptJavalinConfig(JavalinConfig config)
   {
      config.routes.get("/qqq/hooks/crm/confirm/{token}", context -> handle(context, "confirm", false));
      config.routes.post("/qqq/hooks/crm/confirm/{token}", context -> handle(context, "confirm", true));
      config.routes.get("/qqq/hooks/crm/unsubscribe/{token}", context -> handle(context, "unsubscribe", false));
      config.routes.post("/qqq/hooks/crm/unsubscribe/{token}", context -> handle(context, "unsubscribe", true));
   }

   /*******************************************************************************
    ** The signed token authorizes only the identified operation; restore the caller context afterward.
    *******************************************************************************/
   private void handle(Context context, String purpose, boolean post)
   {
      CapturedContext previous = QContext.capture();
      try
      {
         QContext.init(instance, new QSystemUserSession(instance));
         context.header("Cache-Control", "no-store").header("Referrer-Policy", "no-referrer")
            .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'");
         String token = context.pathParam("token");
         new CrmTokens(CrmApi.config()).verify(token, purpose);
         if(post)
         {
            CrmIntakeApi api = new CrmIntakeApi();
            if("confirm".equals(purpose))
            {
               api.confirm(token);
            }
            else
            {
               api.unsubscribe(token);
            }
            page(context, 200, "Preference saved", "Your email preference has been saved.", null);
         }
         else
         {
            String label = "confirm".equals(purpose) ? "Confirm subscription" : "Unsubscribe";
            page(context, 200, label, "Choose the button below to save your email preference.", label);
         }
      }
      catch(QUserFacingException e)
      {
         page(context, 400, "Link unavailable", "This link is invalid or has expired. Please request a new link.", null);
      }
      catch(Exception e)
      {
         page(context, 503, "Please try again", "We could not save your preference. Please try again later.", null);
      }
      finally
      {
         QContext.init(previous);
      }
   }

   /*******************************************************************************
    ** All content is fixed text plus instance branding; the browser posts to its
    ** current URL without embedding any personal data or token.
    *******************************************************************************/
   private void page(Context context, int status, String title, String message, String button)
   {
      var branding = instance == null ? null : instance.getBranding();
      String brandName = branding != null && branding.getAppName() != null && !branding.getAppName().isBlank()
         ? escapeHtml(branding.getAppName()) : "Email Preferences";
      String accent = branding != null && branding.getAccentColor() != null && branding.getAccentColor().matches("#[0-9a-fA-F]{6}")
         ? branding.getAccentColor() : "#2459a6";
      context.status(status).contentType("text/html; charset=utf-8").result("<!doctype html><html lang=\"en\"><head>"
         + "<meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
         + "<meta name=\"color-scheme\" content=\"light dark\"><title>" + escapeHtml(title) + " · " + brandName + "</title>"
         + "<style>:root{color-scheme:light dark}*{box-sizing:border-box}body{margin:0;padding:24px;font:16px/1.6 system-ui,-apple-system,sans-serif;background:#faf7f2;color:#1c1917}"
         + "main{max-width:540px;margin:48px auto;padding:32px;background:#ffffff;border:1px solid #e5e0d8;border-radius:12px}"
         + ".brand{font-size:13px;font-weight:700;letter-spacing:0.06em;text-transform:uppercase;color:" + accent + ";margin:0 0 10px 0}"
         + "h1{margin:0 0 12px 0;font-size:24px;line-height:1.3}p{margin:0 0 20px 0;color:#44403c}"
         + "button{padding:12px 22px;font:inherit;font-weight:600;background:" + accent + ";color:#ffffff;border:0;border-radius:8px;cursor:pointer}"
         + "@media(prefers-color-scheme:dark){body{background:#171412;color:#f6f1e9}main{background:#211d1a;border-color:#3a322c}p{color:#c9bfb4}}</style>"
         + "</head><body><main><div class=\"brand\">" + brandName + "</div><h1>" + escapeHtml(title) + "</h1><p>" + escapeHtml(message) + "</p>"
         + (button == null ? "" : "<form method=\"post\"><button type=\"submit\">" + escapeHtml(button) + "</button></form>")
         + "</main></body></html>");
   }

   /*******************************************************************************
    ** Escape HTML special characters for safe brand rendering.
    *******************************************************************************/
   private static String escapeHtml(String text)
   {
      if(text == null)
      {
         return ("");
      }
      return (text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"));
   }
}
