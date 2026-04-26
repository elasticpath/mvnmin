package com.elasticpath.tools.mavenminimal.diff;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

/**
 * Tests for {@link RepoDiffBuilder} exclude pattern filtering.
 */
public class RepoDiffBuilderTest {

	private static final Set<String> FAKE_DIRTY_FILES = new HashSet<>(Arrays.asList(
			"README.md",
			"src/main/java/Example.java",
			"docs/README.md",
			"notes.txt",
			"module-a/src/main/java/Foo.java",
			"module-a/data.txt"
	));

	private static final Set<String> FAKE_COMMIT_FILES = new HashSet<>(Arrays.asList(
			"CHANGELOG.md",
			"module-b/generated/Output.java"
	));

	private static final Set<String> FAKE_ALL_POMS = new HashSet<>(Arrays.asList(
			"pom.xml",
			"module-a/pom.xml",
			"module-b/pom.xml"
	));

	/**
	 * No exclude patterns: all dirty files pass through.
	 */
	@Test
	void testNoExclusions() {
		RepoDiffBuilder builder = new RepoDiffBuilder();
		builder.withAllCurrentlyDirtyFiles();

		Set<String> result = builder.diff(createMockRepo());
		assertEquals(FAKE_DIRTY_FILES, result,
				"without exclude patterns all dirty files should be returned");
	}

	/**
	 * Exclude 'README.md' at the root level only (not deep paths).
	 */
	@Test
	void testExcludeRootReadme() {
		RepoDiffBuilder builder = new RepoDiffBuilder();
		builder.withAllCurrentlyDirtyFiles();
		builder.withExcludePatterns(Collections.singletonList("README.md"));

		Set<String> result = builder.diff(createMockRepo());
		assertEquals(
				new HashSet<>(Arrays.asList("src/main/java/Example.java", "docs/README.md",
						"notes.txt", "module-a/src/main/java/Foo.java", "module-a/data.txt")),
				result,
				"only root README.md should be excluded, not docs/README.md");
	}

	/**
	 * Exclude all txt files at any depth.
	 */
	@Test
	void testExcludeAllTxtRecursive() {
		RepoDiffBuilder builder = new RepoDiffBuilder();
		builder.withAllCurrentlyDirtyFiles();
		builder.withExcludePatterns(Collections.singletonList("**/*.txt"));

		Set<String> result = builder.diff(createMockRepo());
		assertEquals(
				new HashSet<>(Arrays.asList("README.md", "src/main/java/Example.java",
						"docs/README.md", "module-a/src/main/java/Foo.java")),
				result,
				"**/*.txt should exclude all .txt files at any depth including root");
	}

	/**
	 * Exclude root-level txt files only.
	 */
	@Test
	void testExcludeRootTxtOnly() {
		RepoDiffBuilder builder = new RepoDiffBuilder();
		builder.withAllCurrentlyDirtyFiles();
		builder.withExcludePatterns(Collections.singletonList("*.txt"));

		Set<String> result = builder.diff(createMockRepo());
		assertEquals(
				new HashSet<>(Arrays.asList("README.md", "src/main/java/Example.java",
						"docs/README.md", "module-a/src/main/java/Foo.java",
						"module-a/data.txt")),
				result,
				"*.txt should exclude only root-level .txt files, not nested ones");
	}

	/**
	 * Exclude everything then re-include source files via negation.
	 */
	@Test
	void testNegationReincludes() {
		RepoDiffBuilder builder = new RepoDiffBuilder();
		builder.withAllCurrentlyDirtyFiles();
		builder.withExcludePatterns(Arrays.asList("**", "!**/*.java"));

		Set<String> result = builder.diff(createMockRepo());
		assertEquals(
				new HashSet<>(Arrays.asList("src/main/java/Example.java",
						"module-a/src/main/java/Foo.java")),
				result,
				"only .java files should remain after exclude-all + negation");
	}

	/**
	 * Exclude applies to commitish files but not to --all poms.
	 */
	@Test
	void testExcludeDoesNotAffectAllPomMode() {
		RepoDiffBuilder builder = new RepoDiffBuilder();
		builder.withAllPomFiles();
		builder.withMaxDepth(6);
		builder.withExcludePatterns(Arrays.asList("**/pom.xml", "**/*.md"));

		Set<String> result = builder.diff(createMockRepo());
		assertEquals(FAKE_ALL_POMS, result,
				"--all poms should not be affected by exclude patterns");
	}

	/**
	 * Exclude with multiple patterns works together.
	 * Note: *.txt only matches root-level, not nested files.
	 */
	@Test
	void testMultipleExcludePatterns() {
		RepoDiffBuilder builder = new RepoDiffBuilder();
		builder.withAllCurrentlyDirtyFiles();
		builder.withExcludePatterns(Arrays.asList("*.md", "*.txt"));

		Set<String> result = builder.diff(createMockRepo());
		assertEquals(
				new HashSet<>(Arrays.asList("docs/README.md",
						"src/main/java/Example.java",
						"module-a/src/main/java/Foo.java",
						"module-a/data.txt")),
				result,
				"root *.md and *.txt excluded, nested files and docs/README.md kept");
	}

	/**
	 * Exclude applies to both dirty files and commitish files.
	 * *.md matches root-level .md files from both sources.
	 */
	@Test
	void testExcludeAppliesToCommitishAndDirtyFiles() {
		RepoDiffBuilder builder = new RepoDiffBuilder();
		builder.withAllCurrentlyDirtyFiles();
		builder.withFilesChangedInDiff("HEAD..HEAD~1");
		builder.withExcludePatterns(Collections.singletonList("*.md"));

		Set<String> result = builder.diff(createCommitishMockRepo());
		Set<String> expectedUnion = new HashSet<>(FAKE_DIRTY_FILES);
		expectedUnion.addAll(FAKE_COMMIT_FILES);
		expectedUnion.remove("README.md");
		expectedUnion.remove("CHANGELOG.md");
		assertEquals(expectedUnion, result,
				"root *.md files from both dirty and commitish should be excluded");
	}

	/**
	 * Creates a mock repository that returns FAKE_DIRTY_FILES for dirty files and FAKE_ALL_POMS for all poms.
	 */
	private ProjectRepository createMockRepo() {
		return new ProjectRepository() {
			@Override
			public Set<String> findDirtyFiles() {
				return new HashSet<>(FAKE_DIRTY_FILES);
			}

			@Override
			public Set<String> gitDiffRange(final String commitRange) {
				return Collections.emptySet();
			}

			@Override
			public Set<String> findAllPomFiles(final int maxDepth) {
				return new HashSet<>(FAKE_ALL_POMS);
			}

			@Override
			public Set<String> determineProjectIdsForFilesOrFolders(final Set<String> files) {
				return new HashSet<>(files);
			}
		};
	}

	/**
	 * Creates a mock repository that returns both dirty files and commit files.
	 */
	private ProjectRepository createCommitishMockRepo() {
		return new ProjectRepository() {
			@Override
			public Set<String> findDirtyFiles() {
				return new HashSet<>(FAKE_DIRTY_FILES);
			}

			@Override
			public Set<String> gitDiffRange(final String commitRange) {
				return new HashSet<>(FAKE_COMMIT_FILES);
			}

			@Override
			public Set<String> findAllPomFiles(final int maxDepth) {
				return new HashSet<>(FAKE_ALL_POMS);
			}

			@Override
			public Set<String> determineProjectIdsForFilesOrFolders(final Set<String> files) {
				return new HashSet<>(files);
			}
		};
	}
}
