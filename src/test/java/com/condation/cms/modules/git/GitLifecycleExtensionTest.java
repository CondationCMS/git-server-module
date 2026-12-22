package com.condation.cms.modules.git;

/*-
 * #%L
 * git-server-module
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

import com.condation.cms.api.injector.Injector;
import com.condation.cms.api.site.SiteActivationService;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GitLifecycleExtensionTest {

	@Test
	void runsCheckoutsUnguardedWhenActivationServiceIsNotBound() {
		var injector = mock(Injector.class);
		when(injector.getInstance(SiteActivationService.class)).thenThrow(new IllegalStateException("no binding"));

		assertThat(runs(GitLifecycleExtension.activationGuard(injector))).isTrue();
	}

	@Test
	void runsCheckoutsUnguardedWhenActivationApiIsMissing() {
		var injector = mock(Injector.class);
		when(injector.getInstance(SiteActivationService.class)).thenThrow(new NoClassDefFoundError("SiteActivationService"));

		assertThat(runs(GitLifecycleExtension.activationGuard(injector))).isTrue();
	}

	@Test
	void usesActivationServiceWhenAvailable() {
		var injector = mock(Injector.class);
		var sites = mock(SiteActivationService.class);
		when(sites.runIfEnabled(eq("demo"), any())).thenReturn(false);
		when(injector.getInstance(SiteActivationService.class)).thenReturn(sites);

		assertThat(runs(GitLifecycleExtension.activationGuard(injector))).isFalse();
	}

	private static boolean runs(ActivationGuard guard) {
		var ran = new AtomicBoolean();
		guard.runIfEnabled("demo", () -> ran.set(true));
		return ran.get();
	}
}
