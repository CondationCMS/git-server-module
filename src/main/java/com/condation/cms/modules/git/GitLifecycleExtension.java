package com.condation.cms.modules.git;

/*-
 * #%L
 * backup-module
 * %%
 * Copyright (C) 2025 CondationCMS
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
import com.condation.cms.api.eventbus.events.RepoCheckoutEvent;
import com.condation.cms.api.extensions.server.ServerLifecycleExtensionPoint;
import com.condation.cms.api.feature.features.InjectorFeature;
import com.condation.cms.api.scheduler.CronJobScheduler;
import com.condation.modules.api.annotation.Extension;
import com.condation.cms.api.Constants;
import com.condation.cms.api.eventbus.events.lifecycle.HostDisabledEvent;
import com.condation.cms.api.eventbus.events.lifecycle.HostEnabledEvent;
import com.condation.cms.api.site.SiteActivationService;
import com.condation.cms.api.utils.ServerUtil;

import lombok.extern.slf4j.Slf4j;

/**
 *
 * @author t.marx
 */
@Slf4j
@Extension(ServerLifecycleExtensionPoint.class)
public class GitLifecycleExtension extends ServerLifecycleExtensionPoint {

	@Override
	public void stopped() {
	}

	@Override
	public void started() {
		try {
			var injector = getContext().get(InjectorFeature.class).injector();
			var scheduler = injector.getInstance(Constants.DiScopes.SERVER, CronJobScheduler.class);
			var events = injector.getInstance(Constants.DiScopes.SERVER, EventBus.class);
			var manager = new RepositoryManager(scheduler, injector.getInstance(SiteActivationService.class));
			getContext().add(RepositoryManager.class, manager);
			events.register(RepoCheckoutEvent.class, event -> manager.updateRepo(event.repo()));
			events.register(HostDisabledEvent.class, event -> manager.paused(event.host()));
			events.register(HostEnabledEvent.class, event -> manager.resume(event.host()));
			manager.init(ServerUtil.getPath("config/git.yaml"));
		} catch (Exception ex) {
			log.error("error starting git module", ex);
		}
	}
}
