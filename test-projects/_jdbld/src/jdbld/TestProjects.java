/*
 * JDrupes Builder
 * Copyright (C) 2026 Michael N. Lipp
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package jdbld;

import static org.jdrupes.builder.api.Intent.Consume;
import org.jdrupes.builder.api.Project;
import org.jdrupes.builder.core.AbstractProject;
import org.jdrupes.builder.mvnrepo.MvnRepoLookup;

/**
 * This project serves as a common root for all test projects.
 */
public class TestProjects extends AbstractProject {

    public TestProjects() {
        super(name("test-projects"));
    }

    /**
     * Common setup used by all test project configurations.
     * 
     * @param project
     */
    public static void testProjectSetup(Project project) {
        project.dependency(Consume, new MvnRepoLookup()
            .bom("org.junit:junit-bom:5.14.2")
            .resolve("org.junit.jupiter:junit-jupiter-api")
            .resolve("org.junit.jupiter:junit-jupiter-engine")
            .resolve("org.junit.platform:junit-platform-launcher"));
        // The tests launch builds, which log via flogger. The forked
        // JVM's class path must provide a logging platform.
        project.dependency(Consume, new MvnRepoLookup().resolve(
            "com.google.flogger:flogger-system-backend:0.9",
            "org.slf4j:slf4j-api:2.0.17",
            "org.slf4j:slf4j-jdk14:2.0.17"));
    }
}
