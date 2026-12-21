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

import com.condation.cms.api.extensions.server.SiteProvisioningExtensionPoint.Preparation;
import com.condation.cms.api.feature.Feature;
import com.condation.cms.api.scheduler.CronJobScheduler;
import com.condation.cms.api.site.SiteActivationService;
import com.condation.cms.api.utils.ServerUtil;
import com.condation.cms.modules.git.tasks.CloneTask;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.jgit.api.Git;

/**
 *
 * @author t.marx
 */
@RequiredArgsConstructor
@Slf4j
public class RepositoryManager implements Feature {

	private final CronJobScheduler scheduler;
	private final SiteActivationService activation;
	private final List<Repo> repos = new CopyOnWriteArrayList<>();
	private Path configFile;

	public void init(Path file) throws IOException {
		configFile = file;
		repos.addAll(configured());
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

	private List<Repo> configured() throws IOException {
		if (Files.notExists(configFile)) {
			return List.of();
		}
		try {
			var config = Config.load(configFile);
			return config == null || config.getRepos() == null ? List.of() : List.copyOf(config.getRepos());
		} catch (RuntimeException ex) {
			// YAML diagnostics can contain credentials. Do not send them over IPC.
			throw new IOException("Invalid config/git.yaml");
		}
	}

	public Set<String> siteIds() throws IOException {
		return configured().stream().map(Repo::getSite).filter(id -> id != null && !id.isBlank())
				.collect(Collectors.toSet());
	}

	public Preparation prepare(String id) throws IOException {
		var selected = configured().stream().filter(repo -> id.equals(repo.getSite())).toList();
		if (selected.isEmpty()) {
			throw new IOException("No Git repository configured for " + id);
		}
		var additions = new ArrayList<Repo>();
		var names = new HashSet<String>();
		var folders = new HashSet<Path>();
		for (var repo : selected) {
			if (repo.getName() == null || repo.getName().isBlank() || repo.getFolder() == null
					|| repo.getFolder().isBlank() || repo.getUri() == null || repo.getBranch() == null
					|| repo.getCron() == null) {
				throw new IOException("Incomplete Git configuration for " + id);
			}
			var path = folder(repo);
			if (!names.add(repo.getName()) || !folders.add(path)) {
				throw new IOException("Duplicate repository name or folder for " + id);
			}
			var existing = repos.stream().filter(r -> repo.getName().equals(r.getName()) || path.equals(folder(r)))
					.findFirst();
			if (existing.isPresent() && !existing.get().equals(repo)) {
				throw new IOException("Repository name or folder already in use: " + repo.getName());
			}
			if (existing.isEmpty()) {
				additions.add(repo);
			}
			ensureCheckout(existing.orElse(repo));
		}

		return new Preparation() {
			private final List<Repo> scheduled = new ArrayList<>();
			private final GitScheduler jobs = new GitScheduler(scheduler);

			@Override
			public List<Path> folders() {
				return List.copyOf(folders);
			}

			@Override
			public void start() throws IOException {
				for (var repo : additions) {
					try {
						jobs.schedule(repo, () -> checkout(repo, false));
						scheduled.add(repo);
					} catch (RuntimeException e) {
						throw new IOException("Cannot schedule " + repo.getName() + ". Check cron and job name.", e);
					}
				}
				repos.addAll(scheduled);
			}

			@Override
			public void rollback() {
				repos.removeAll(scheduled);
				scheduled.forEach(jobs::remove);
			}
		};
	}

	private static Path folder(Repo repo) {
		return ServerUtil.getPath(repo.getFolder()).toAbsolutePath().normalize();
	}

	private void ensureCheckout(Repo repo) throws IOException {
		synchronized (repo) {
			try {
				new CloneTask(repo).call();
				try (var git = Git.open(folder(repo).toFile())) {
					var origin = git.getRepository().getConfig().getString("remote", "origin", "url");
					if (!repo.getUri().equals(origin) || !repo.getBranch().equals(git.getRepository().getBranch())) {
						throw new IOException("Unexpected remote or branch");
					}
				}
			} catch (Exception e) {
				throw new IOException("Cannot check out " + repo.getName() + ". Check the target folder, remote and branch.");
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
