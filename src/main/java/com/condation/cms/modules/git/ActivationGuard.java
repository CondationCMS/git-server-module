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

/**
 * Runs checkouts only while the repository's site is enabled. The module owns this type so that it still starts on
 * CMS builds without site activation support.
 */
@FunctionalInterface
public interface ActivationGuard {

	/** Used when the CMS has no site activation support: every checkout runs. */
	ActivationGuard UNGUARDED = (site, work) -> {
		work.run();
		return true;
	};

	/**
	 * @return true if the work ran, false if the site is disabled
	 */
	boolean runIfEnabled(String site, Runnable work);
}
