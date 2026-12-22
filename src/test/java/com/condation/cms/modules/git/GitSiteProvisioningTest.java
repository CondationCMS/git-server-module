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

import com.condation.cms.api.module.ServerModuleContext;
import java.io.IOException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitSiteProvisioningTest {

	@Test
	void reportsClearErrorWhenModuleIsNotStarted() {
		var provisioning = new GitSiteProvisioning();
		provisioning.setContext(new ServerModuleContext());

		assertThatThrownBy(provisioning::siteIds).isInstanceOf(IOException.class)
				.hasMessage("Git module not started");
		assertThatThrownBy(() -> provisioning.prepare("demo")).isInstanceOf(IOException.class)
				.hasMessage("Git module not started");
	}
}
