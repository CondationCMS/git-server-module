package com.condation.cms.modules.git;

/*-
 * #%L
 * cms-git
 * %%
 * Copyright (C) 2023 - 2024 CondationCMS
 * %%
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public
 * License along with this program.  If not, see
 * <http://www.gnu.org/licenses/gpl-3.0.html>.
 * #L%
 */

import com.condation.cms.api.eventbus.EventBus;
import com.condation.cms.api.eventbus.events.lifecycle.HostDisabledEvent;
import com.condation.cms.api.eventbus.events.lifecycle.HostEnabledEvent;
import com.condation.cms.api.injector.Injector;
import com.condation.cms.api.site.SiteActivationService;

/**
 * All references to the CMS site activation API. This class is only loaded on demand, so a missing API surfaces as a
 * LinkageError at the call site, where the caller can fall back.
 */
final class SiteActivation {

	private SiteActivation() {
	}

	static ActivationGuard guard(Injector injector) {
		var service = injector.getInstance(SiteActivationService.class);
		if (service == null) {
			throw new IllegalStateException("No SiteActivationService bound");
		}
		return service::runIfEnabled;
	}

	static void registerEvents(EventBus events, RepositoryManager manager) {
		events.register(HostDisabledEvent.class, event -> manager.paused(event.host()));
		events.register(HostEnabledEvent.class, event -> manager.resume(event.host()));
	}
}
