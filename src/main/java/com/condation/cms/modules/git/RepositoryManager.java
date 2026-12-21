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

import com.condation.cms.api.scheduler.CronJobScheduler;
import com.condation.cms.api.site.SiteActivationService;
import com.condation.cms.api.utils.ServerUtil;
import com.condation.cms.modules.git.tasks.CloneTask;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 *
 * @author t.marx
 */
@RequiredArgsConstructor
@Slf4j
public class RepositoryManager {

	private final CronJobScheduler scheduler;
	private final SiteActivationService activation;
	private List<Repo> repos = List.of();

	public void init(Path configFile) throws Exception {
		if (!Files.exists(configFile)) {
			log.info("no repository configuration found");
			return;
		}
		var config = Config.load(configFile);
		if (config == null || config.getRepos() == null) {
			return;
		}
		repos = List.copyOf(config.getRepos());
		var gitScheduler = new GitScheduler(scheduler);
		for (var repo : repos) {
			checkout(repo, true);
			try {
				gitScheduler.schedule(repo, () -> checkout(repo, false));
			} catch (Exception ex) {
				log.error("Failed to schedule repository {}", repo.getName(), ex);
			}
		}
	}

	public void updateRepo(String name) {
		repos.stream().filter(repo -> name.equals(repo.getName())).findFirst()
				.ifPresentOrElse(repo -> checkout(repo, false),
						() -> log.warn("Repository {} not found", name));
	}

	public void paused(String site) {
		repos.stream().filter(repo -> site.equals(repo.getSite()))
				.forEach(repo -> log.info("Paused repository {}", repo.getName()));
	}

	public void resume(String site) {
		repos.stream().filter(repo -> site.equals(repo.getSite()))
				.forEach(repo -> Thread.startVirtualThread(() -> checkout(repo, false)));
	}

	private void checkout(Repo repo, boolean initial) {
		// Cron, manual checkout and resume all use the same lock and activation check.
		synchronized (repo) {
			Runnable work = () -> {
				try {
					if (initial || Files.notExists(ServerUtil.getPath(repo.getFolder()))) {
						new CloneTask(repo).call();
					} else {
						UpdateRepoJob.execute(repo);
					}
				} catch (Exception ex) {
					log.error("Failed to check out repository {}", repo.getName(), ex);
				}
			};
			if (repo.getSite() == null || repo.getSite().isBlank()) {
				work.run();
			} else if (!activation.runIfEnabled(repo.getSite(), work)) {
				log.debug("Skipping paused repository {}", repo.getName());
			}
		}
	}
}
