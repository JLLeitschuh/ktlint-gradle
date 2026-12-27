package org.jlleitschuh.gradle.ktlint

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@DisabledOnOs(OS.WINDOWS)
internal class GitHookScriptTest {
    @TempDir
    lateinit var temporaryFolder: File

    private class CommandResult(
        val exitCode: Int,
        val output: String
    )

    @BeforeEach
    fun requireGitAndShell() {
        assumeTrue(canRun("git", "--version"), "git is required to run the generated hook")
        assumeTrue(canRun("sh", "-c", "exit 0"), "sh is required to run the generated hook")
    }

    @DisplayName("Hook should stash unstaged changes while ktlint runs in a regular repository")
    @Test
    fun hookStashesUnstagedChangesInRegularRepository() {
        val repository = createRepository()

        assertHookRunsOnStagedChangesOnly(repository)
    }

    @DisplayName("Hook should stash unstaged changes while ktlint runs in a git worktree")
    @Test
    fun hookStashesUnstagedChangesInWorktree() {
        val worktree = temporaryFolder.resolve("worktree")
        git(createRepository(), "worktree", "add", "--quiet", worktree.absolutePath, "-b", "feature")
        assertThat(worktree.resolve(".git")).isFile

        assertHookRunsOnStagedChangesOnly(worktree)
    }

    private fun assertHookRunsOnStagedChangesOnly(workingTree: File) {
        val sourceFile = workingTree.resolve("Main.kt")
        sourceFile.writeText("val value = 2\n")
        git(workingTree, "add", "Main.kt")
        sourceFile.writeText("val value = 3\n")

        // Stands in for the Gradle wrapper: records what the working tree contained while ktlint would have run
        val wrapperLog = workingTree.resolve("gradle-saw-main-kt.txt")
        workingTree.resolve("gradlew").apply {
            writeText("#!/bin/sh\ncat Main.kt > ${wrapperLog.name}\n")
            setExecutable(true)
        }
        val hook = workingTree.resolve("hook.sh")
        hook.writeText(
            "$shShebang${generateGitHook(CHECK_PARENT_TASK_NAME, shouldUpdateCommit = false, gradleRootDirPrefix = "")}"
        )

        val result = run(workingTree, "sh", hook.absolutePath)

        assertThat(result.output).doesNotContain("Not a directory")
        assertThat(result.exitCode).describedAs(result.output).isZero
        assertThat(wrapperLog.readText()).describedAs("Content seen by ktlint").isEqualTo("val value = 2\n")
        assertThat(sourceFile.readText()).describedAs("Unstaged change restored").isEqualTo("val value = 3\n")
        val gitDir = File(git(workingTree, "rev-parse", "--git-dir").trim()).let {
            if (it.isAbsolute) it else workingTree.resolve(it)
        }
        assertThat(gitDir.resolve("unstaged-ktlint-git-hook.diff")).doesNotExist()
    }

    private fun createRepository(): File {
        val repository = temporaryFolder.resolve("repository").also { it.mkdirs() }
        git(repository, "init", "--quiet")
        repository.resolve("Main.kt").writeText("val value = 1\n")
        git(repository, "add", "Main.kt")
        git(repository, "commit", "--quiet", "-m", "Initial commit")
        return repository
    }

    private fun git(
        workingDir: File,
        vararg args: String
    ): String {
        val result = run(
            workingDir,
            "git",
            "-c", "user.name=Test",
            "-c", "user.email=test@example.com",
            "-c", "commit.gpgsign=false",
            *args
        )
        check(result.exitCode == 0) { "git ${args.joinToString(" ")} failed: ${result.output}" }
        return result.output
    }

    private fun run(
        workingDir: File,
        vararg command: String
    ): CommandResult {
        val process = ProcessBuilder(*command)
            .directory(workingDir)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(2, TimeUnit.MINUTES)) { "${command.joinToString(" ")} timed out" }
        return CommandResult(process.exitValue(), output)
    }

    private fun canRun(vararg command: String): Boolean = try {
        run(temporaryFolder, *command).exitCode == 0
    } catch (e: IOException) {
        false
    }
}
