/*	Copyright 2021 Elastic Path Software Inc.

	Licensed under the Apache License, Version 2.0 (the "License");
	you may not use this file except in compliance with the License.
	You may obtain a copy of the License at

	http://www.apache.org/licenses/LICENSE-2.0

	Unless required by applicable law or agreed to in writing, software
	distributed under the License is distributed on an "AS IS" BASIS,
	WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
	See the License for the specific language governing permissions and
	limitations under the License.
*/

package com.elasticpath.tools.mavenminimal.diff;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import com.elasticpath.tools.mavenminimal.config.XmlMvnMinConfig;
import com.elasticpath.tools.mavenminimal.util.Logger;

/**
 * Builds up options to perform a diff on a ProjectRepository, and performs that diff.
 */
public class RepoDiffBuilder {

	private static final int GLOB_PATTERN_PREFIX_LENGTH = 3;

	private String commitish;
	private boolean includeDirtyFiles;
	private boolean includeAllPoms;
	private int maxDepth;
	private final List<String> excludePatterns = new ArrayList<>();

	/**
	 * Force all pom.xml files to be included.
	 * @return this instance.
	 */
	public RepoDiffBuilder withAllPomFiles() {
		includeAllPoms = true;
		return this;
	}

	/**
	 * @param maxDepth the maximum number of folders down to go
	 * @return this instance.
	 */
	public RepoDiffBuilder withMaxDepth(final int maxDepth) {
		this.maxDepth = maxDepth;
		return this;
	}

	/**
	 * @param commitish include files changes in the supplied git diff.
	 * @return this instance.
	 */
	public RepoDiffBuilder withFilesChangedInDiff(final String commitish) {
		this.commitish = commitish;
		return this;
	}

	/**
	 * Include all currently dirty file system files.
	 * @return this instance.
	 */
	public RepoDiffBuilder withAllCurrentlyDirtyFiles() {
		includeDirtyFiles = true;
		return this;
	}

	/**
	 * @param excludePatterns list of glob patterns to exclude (negated with '!' prefix).
	 * @return this instance.
	 */
	public RepoDiffBuilder withExcludePatterns(final List<String> excludePatterns) {
		this.excludePatterns.addAll(excludePatterns);
		return this;
	}

	/**
	 * Find the set of differences.
	 * @param projectRepository the repository to run the diff against.
	 * @return the set of changed files.
	 */
	public Set<String> diff(final ProjectRepository projectRepository) {
		final Set<String> gitFiles = new HashSet<>();

		if (commitish != null) {
			Set<String> activatedByCommitish = projectRepository.gitDiffRange(commitish);
			gitFiles.addAll(activatedByCommitish);
			Logger.debug("These changes found in a commitish (" + commitish + "): " + activatedByCommitish);
		}

		if (includeDirtyFiles) {
			Set<String> changedFiles = projectRepository.findDirtyFiles();
			gitFiles.addAll(changedFiles);
			Logger.debug("Git status found these files are changed: " + changedFiles);
		}

		filterExcludedFiles(gitFiles);

		final Set<String> files = new HashSet<>(gitFiles);

		if (includeAllPoms) {
			Set<String> allPoms = projectRepository.findAllPomFiles(maxDepth);
			files.addAll(allPoms);
			Logger.debug("Adding all the pom files found (maxDepth=" + maxDepth + "): " + allPoms);
		}

		if (files.contains(XmlMvnMinConfig.MVNMIN_CONFIG_FILE_NAME)) {
			Logger.debug("Change detected in " + XmlMvnMinConfig.MVNMIN_CONFIG_FILE_NAME + ", ignoring.");
			files.remove(XmlMvnMinConfig.MVNMIN_CONFIG_FILE_NAME);
		}

		Logger.debug("Consolidated list of activated files: " + files);

		Set<String> projectIds = projectRepository.determineProjectIdsForFilesOrFolders(files);
		Logger.debug("Projects activated from files (" + projectIds.size() + "): " + projectIds);

		return projectIds;
	}

	private void filterExcludedFiles(final Set<String> files) {
		if (excludePatterns.isEmpty()) {
			return;
		}

		for (Iterator<String> iter = files.iterator(); iter.hasNext();) {
			String filePath = iter.next();
			Path path = Paths.get(filePath);
			boolean excluded = false;

			for (String pattern : excludePatterns) {
				boolean negated = pattern.startsWith("!");
				String globPattern = negated ? pattern.substring(1) : pattern;
				PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + globPattern);

				boolean matches = matcher.matches(path);

				// Patterns starting with **/ should also match root-level files
				// (Java's PathMatcher requires a directory separator for **/ to match)
				if (!matches && globPattern.startsWith("**/")) {
					String filenamePattern = globPattern.substring(GLOB_PATTERN_PREFIX_LENGTH);
					PathMatcher filenameMatcher = FileSystems.getDefault()
							.getPathMatcher("glob:" + filenamePattern);
					matches = filenameMatcher.matches(path.getFileName());
				}

				if (matches) {
					if (negated) {
						excluded = false;
						Logger.debug("Re-including " + filePath + " via negation pattern " + pattern);
					} else {
						excluded = true;
						Logger.debug("Excluding " + filePath + " via pattern " + pattern);
					}
				}
			}

			if (excluded) {
				iter.remove();
			}
		}
	}

}
