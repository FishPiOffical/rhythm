/*
 * Rhythm - A modern community (forum/BBS/SNS/blog) platform written in Java.
 * Modified version from Symphony, Thanks Symphony :)
 * Copyright (C) 2012-present, b3log.org
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.b3log.symphony.processor;

import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.symphony.service.ApiV3CreditRegistry;
import org.b3log.symphony.util.ApiV3Requests;

@Singleton
public class ApiV3CreditProcessor {
    @Inject private ApiV3CreditRegistry registry;

    public static void register() {
        final var processor = BeanManager.getInstance().getReference(ApiV3CreditProcessor.class);
        Dispatcher.post("/internal/credit/v1/clients", processor::sync, processor::authenticate);
    }

    public void authenticate(final RequestContext context) {
        context.getResponse().setHeader("Cache-Control", "no-store");
        final byte[] body = context.getRequest().getBytes();
        if (!ApiV3CreditRegistry.valid(System.getenv("FISHPI_CREDIT_REGISTRY_KEY"),
                context.header("X-Credit-Time"), context.header("X-Credit-Signature"),
                body, System.currentTimeMillis() / 1000)) {
            ApiV3Processor.error(context, 401, "unauthorized", "服务凭据无效");
            context.abort();
            return;
        }
        context.attr("creditCommand", body.clone());
        context.handle();
    }

    public void sync(final RequestContext context) {
        ApiV3Requests.respond(context, () -> registry.apply((byte[]) context.attr("creditCommand")));
    }
}
