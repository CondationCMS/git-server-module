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

import com.condation.cms.api.scheduler.CronJob;
import com.condation.cms.api.scheduler.CronJobScheduler;
import com.condation.cms.api.site.SiteActivationService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class RepositoryManagerTest {

	@Test
	void guardsCloneCronAndManualCheckoutAndUpdatesOnResume(@TempDir Path temp) throws Exception {
		var origin = Files.createDirectory(temp.resolve("origin"));
		var target = temp.resolve("target");
		var config = temp.resolve("git.yaml");
		Files.writeString(config, """
				repos:
				  - name: content
				    site: demo
				    uri: '%s'
				    folder: '%s'
				    branch: main
				    cron: '0 */5 * * * ?'
				    credentials: {username: user, password: test}
				""".formatted(origin.toUri(), target));
		var scheduler = mock(CronJobScheduler.class);
		var sites = mock(SiteActivationService.class);
		var enabled = new AtomicBoolean(false);
		var resumed = new CountDownLatch(1);
		when(sites.runIfEnabled(eq("demo"), any())).thenAnswer(call -> {
			if (!enabled.get()) {
				return false;
			}
			call.getArgument(1, Runnable.class).run();
			resumed.countDown();
			return true;
		});
		try (var git = Git.init().setInitialBranch("main").setDirectory(origin.toFile()).call()) {
			commit(git, origin, "one");
			var manager = new RepositoryManager(scheduler, guard(sites));
			manager.init(config);
			var job = ArgumentCaptor.forClass(CronJob.class);
			verify(scheduler).schedule(any(), eq("git-update-content"), job.capture());
			job.getValue().accept(null);
			manager.updateRepo("content");
			assertThat(target).doesNotExist();

			enabled.set(true);
			manager.resume("other");
			assertThat(target).doesNotExist();
			manager.resume("demo");
			assertThat(resumed.await(10, TimeUnit.SECONDS)).isTrue();
			assertThat(target.resolve("page")).hasContent("one");

			enabled.set(false);
			commit(git, origin, "two");
			manager.updateRepo("content");
			job.getValue().accept(null);
			assertThat(target.resolve("page")).hasContent("one");
			enabled.set(true);
			job.getValue().accept(null);
			assertThat(target.resolve("page")).hasContent("two");
			commit(git, origin, "three");
			manager.updateRepo("content");
			assertThat(target.resolve("page")).hasContent("three");
		}
	}

	@Test
	void discoversAddedSiteAndSchedulesOnlyOnceAfterValidation(@TempDir Path temp) throws Exception {
		var origin = Files.createDirectory(temp.resolve("origin"));
		var target = temp.resolve("hosts/demo");
		var config = temp.resolve("git.yaml");
		var scheduler = mock(CronJobScheduler.class);
		var manager = new RepositoryManager(scheduler, guard(mock(SiteActivationService.class)));
		manager.init(config);
		assertThat(manager.siteIds()).isEmpty();
		try (var git = Git.init().setInitialBranch("main").setDirectory(origin.toFile()).call()) {
			commit(git, origin, "one");
			Files.writeString(config, """
					repos:
					  - name: content
					    site: demo
					    uri: '%s'
					    folder: '%s'
					    branch: main
					    cron: '0 */5 * * * ?'
					""".formatted(origin.toUri(), target));
			assertThat(manager.siteIds()).containsExactly("demo");
			assertThat(target).doesNotExist();
			var registration = manager.prepare("demo");
			assertThat(registration.folders()).containsExactly(target);
			assertThat(target.resolve("page")).hasContent("one");
			verifyNoInteractions(scheduler);
			registration.start();
			manager.prepare("demo").start();
			verify(scheduler).schedule(any(), eq("git-update-content"), any());
			registration.rollback();
			verify(scheduler).remove("git-update-content");
			verifyNoMoreInteractions(scheduler);
		}
	}

	@Test
	void acceptsRegisteredRepoWhenOnlyCredentialsChanged(@TempDir Path temp) throws Exception {
		var origin = Files.createDirectory(temp.resolve("origin"));
		var target = temp.resolve("target");
		var config = temp.resolve("git.yaml");
		var entry = """
				repos:
				  - name: content
				    site: demo
				    uri: '%s'
				    folder: '%s'
				    branch: main
				    cron: '0 */5 * * * ?'
				    credentials: {username: user, password: %s}
				""";
		try (var git = Git.init().setInitialBranch("main").setDirectory(origin.toFile()).call()) {
			commit(git, origin, "one");
			Files.writeString(config, entry.formatted(origin.toUri(), target, "old"));
			var manager = new RepositoryManager(mock(CronJobScheduler.class), guard(enabledSites()));
			manager.init(config);

			Files.writeString(config, entry.formatted(origin.toUri(), target, "rotated"));

			assertThat(manager.prepare("demo").folders()).containsExactly(target);
		}
	}

	@Test
	void rejectsRepoWhoseFolderBelongsToAnotherRegisteredRepo(@TempDir Path temp) throws Exception {
		var origin = Files.createDirectory(temp.resolve("origin"));
		var target = temp.resolve("target");
		var config = temp.resolve("git.yaml");
		try (var git = Git.init().setInitialBranch("main").setDirectory(origin.toFile()).call()) {
			commit(git, origin, "one");
			Files.writeString(config, """
					repos:
					  - name: base
					    uri: '%1$s'
					    folder: '%2$s'
					    branch: main
					    cron: '0 */5 * * * ?'
					""".formatted(origin.toUri(), target));
			var manager = new RepositoryManager(mock(CronJobScheduler.class), guard(enabledSites()));
			manager.init(config);
			Files.writeString(config, """
					repos:
					  - name: content
					    site: demo
					    uri: '%1$s'
					    folder: '%2$s'
					    branch: main
					    cron: '0 */5 * * * ?'
					""".formatted(origin.toUri(), target));

			assertThatThrownBy(() -> manager.prepare("demo")).isInstanceOf(IOException.class)
					.hasMessage("Repository name or folder already in use: content");
		}
	}

	@Test
	void doesNotCloneRegisteredRepoOfDisabledSiteWhilePreparing(@TempDir Path temp) throws Exception {
		var origin = Files.createDirectory(temp.resolve("origin"));
		var target = temp.resolve("target");
		var config = temp.resolve("git.yaml");
		try (var git = Git.init().setInitialBranch("main").setDirectory(origin.toFile()).call()) {
			commit(git, origin, "one");
			Files.writeString(config, """
					repos:
					  - name: content
					    site: demo
					    uri: '%s'
					    folder: '%s'
					    branch: main
					    cron: '0 */5 * * * ?'
					""".formatted(origin.toUri(), target));
			var manager = new RepositoryManager(mock(CronJobScheduler.class), guard(mock(SiteActivationService.class)));
			manager.init(config);

			var preparation = manager.prepare("demo");

			assertThat(preparation.folders()).containsExactly(target);
			assertThat(target).doesNotExist();
		}
	}

	@Test
	void reportsCloneFailureSeparatelyFromRemoteMismatch(@TempDir Path temp) throws Exception {
		var origin = Files.createDirectory(temp.resolve("origin"));
		var other = Files.createDirectory(temp.resolve("other"));
		var target = temp.resolve("target");
		var config = temp.resolve("git.yaml");
		var entry = """
				repos:
				  - name: content
				    site: demo
				    uri: '%s'
				    folder: '%s'
				    branch: %s
				    cron: '0 */5 * * * ?'
				""";
		try (var git = Git.init().setInitialBranch("main").setDirectory(origin.toFile()).call();
				var second = Git.init().setInitialBranch("main").setDirectory(other.toFile()).call()) {
			commit(git, origin, "one");
			commit(second, other, "other");
			var manager = new RepositoryManager(mock(CronJobScheduler.class), guard(enabledSites()));
			manager.init(config);

			Files.writeString(config, entry.formatted(origin.toUri(), target, "missing"));
			assertThatThrownBy(() -> manager.prepare("demo")).isInstanceOf(IOException.class)
					.hasMessage("Cannot clone content. Check the uri, branch and credentials.");

			Git.cloneRepository().setURI(other.toUri().toString()).setDirectory(target.toFile()).call().close();
			Files.writeString(config, entry.formatted(origin.toUri(), target, "main"));
			assertThatThrownBy(() -> manager.prepare("demo")).isInstanceOf(IOException.class)
					.hasMessage("Folder of content contains another remote or branch.");
		}
	}

	@Test
	void preparesWhileScheduledCheckoutWaitsForActivationLock(@TempDir Path temp) throws Exception {
		var origin = Files.createDirectory(temp.resolve("origin"));
		var target = temp.resolve("target");
		var config = temp.resolve("git.yaml");
		Files.writeString(config, """
				repos:
				  - name: content
				    site: demo
				    uri: '%s'
				    folder: '%s'
				    branch: main
				    cron: '0 */5 * * * ?'
				""".formatted(origin.toUri(), target));
		var scheduler = mock(CronJobScheduler.class);
		var sites = mock(SiteActivationService.class);
		var enabling = new AtomicBoolean(false);
		var waiting = new CountDownLatch(1);
		var enabled = new CountDownLatch(1);
		// While enabling, the core holds the site's activation lock: runIfEnabled blocks until enable is done.
		when(sites.runIfEnabled(eq("demo"), any())).thenAnswer(call -> {
			if (enabling.get()) {
				waiting.countDown();
				enabled.await();
			}
			call.getArgument(1, Runnable.class).run();
			return true;
		});
		try (var git = Git.init().setInitialBranch("main").setDirectory(origin.toFile()).call()) {
			commit(git, origin, "one");
			var manager = new RepositoryManager(scheduler, guard(sites));
			manager.init(config);
			var job = ArgumentCaptor.forClass(CronJob.class);
			verify(scheduler).schedule(any(), eq("git-update-content"), job.capture());

			enabling.set(true);
			var cron = Thread.ofPlatform().start(() -> job.getValue().accept(null));
			assertThat(waiting.await(10, TimeUnit.SECONDS)).isTrue();
			var preparation = CompletableFuture.supplyAsync(() -> {
				try {
					return manager.prepare("demo");
				} catch (IOException e) {
					throw new RuntimeException(e);
				}
			});
			try {
				assertThat(preparation.get(10, TimeUnit.SECONDS).folders()).containsExactly(target);
			} finally {
				enabled.countDown();
				cron.join(10_000);
			}
		}
	}

	@Test
	void keepsJobOfFirstStartWhenConcurrentPreparationIsRolledBack(@TempDir Path temp) throws Exception {
		var origin = Files.createDirectory(temp.resolve("origin"));
		var target = temp.resolve("target");
		var config = temp.resolve("git.yaml");
		var scheduler = mock(CronJobScheduler.class);
		var jobs = new java.util.HashSet<String>();
		doAnswer(call -> {
			if (!jobs.add(call.getArgument(1, String.class))) {
				throw new IllegalStateException("duplicate job");
			}
			return null;
		}).when(scheduler).schedule(any(), any(), any());
		var manager = new RepositoryManager(scheduler, guard(enabledSites()));
		manager.init(config);
		try (var git = Git.init().setInitialBranch("main").setDirectory(origin.toFile()).call()) {
			commit(git, origin, "one");
			Files.writeString(config, """
					repos:
					  - name: content
					    site: demo
					    uri: '%s'
					    folder: '%s'
					    branch: main
					    cron: '0 */5 * * * ?'
					""".formatted(origin.toUri(), target));
			var first = manager.prepare("demo");
			var second = manager.prepare("demo");

			first.start();
			try {
				second.start();
			} catch (IOException e) {
				second.rollback();
			}

			verify(scheduler).schedule(any(), eq("git-update-content"), any());
			verify(scheduler, never()).remove(any());
			commit(git, origin, "two");
			manager.updateRepo("content");
			assertThat(target.resolve("page")).hasContent("two");
		}
	}

	private static ActivationGuard guard(SiteActivationService sites) {
		return sites::runIfEnabled;
	}

	private static SiteActivationService enabledSites() {
		var sites = mock(SiteActivationService.class);
		when(sites.runIfEnabled(any(), any())).thenAnswer(call -> {
			call.getArgument(1, Runnable.class).run();
			return true;
		});
		return sites;
	}

	private void commit(Git git, Path origin, String text) throws Exception {
		Files.writeString(origin.resolve("page"), text);
		git.add().addFilepattern("page").call();
		git.commit().setMessage(text).setAuthor("Test", "test@example.org")
				.setCommitter("Test", "test@example.org").call();
	}
}
