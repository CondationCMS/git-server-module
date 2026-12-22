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

import com.condation.cms.api.extensions.server.SiteProvisioningExtensionPoint;
import com.condation.modules.api.annotation.Extension;
import java.io.IOException;
import java.util.Set;

@Extension(SiteProvisioningExtensionPoint.class)
public class GitSiteProvisioning extends SiteProvisioningExtensionPoint {

	@Override
	public String source() {
		return "git";
	}

	@Override
	public Set<String> siteIds() throws IOException {
		return manager().siteIds();
	}

	@Override
	public Preparation prepare(String siteId) throws IOException {
		return manager().prepare(siteId);
	}

	private RepositoryManager manager() throws IOException {
		var manager = getContext().get(RepositoryManager.class);
		if (manager == null) {
			throw new IOException("Git module not started");
		}
		return manager;
	}
}
