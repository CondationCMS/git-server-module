package com.condation.cms.modules.git.tasks;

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

import com.condation.cms.modules.git.Repo;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class PartialCredentialsTest {

	@Test
	void clonesAndFetchesPublicRepoWhenCredentialsHaveNoPassword(@TempDir Path temp) throws Exception {
		var origin = Files.createDirectory(temp.resolve("origin"));
		var target = temp.resolve("target");
		try (var git = Git.init().setInitialBranch("main").setDirectory(origin.toFile()).call()) {
			Files.writeString(origin.resolve("page"), "one");
			git.add().addFilepattern("page").call();
			git.commit().setMessage("one").setAuthor("Test", "test@example.org")
					.setCommitter("Test", "test@example.org").call();
		}
		var credentials = new Repo.Credentials();
		credentials.setUsername("user");
		var repo = new Repo();
		repo.setName("content");
		repo.setUri(origin.toUri().toString());
		repo.setFolder(target.toString());
		repo.setBranch("main");
		repo.setCredentials(credentials);

		assertThat(new CloneTask(repo).call()).isTrue();
		assertThat(target.resolve("page")).hasContent("one");
		assertThat(new FetchTask(repo).call()).isTrue();
	}
}
