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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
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
			var manager = new RepositoryManager(scheduler, sites);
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
		var manager = new RepositoryManager(scheduler, mock(SiteActivationService.class));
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

	private void commit(Git git, Path origin, String text) throws Exception {
		Files.writeString(origin.resolve("page"), text);
		git.add().addFilepattern("page").call();
		git.commit().setMessage(text).setAuthor("Test", "test@example.org")
				.setCommitter("Test", "test@example.org").call();
	}
}
