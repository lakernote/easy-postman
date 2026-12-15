package com.laker.postman.architecture;

import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class AgentSkillsConventionsTest {

    private static final String SKILLS_DIR = ".agents/skills";
    private static final Pattern NAME = Pattern.compile("^name:\\h*(\\S+)\\h*$", Pattern.MULTILINE);
    private static final Pattern DESCRIPTION = Pattern.compile("^description:\\h*(.+)$", Pattern.MULTILINE);
    private static final Pattern KEBAB_CASE = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");
    private static final Pattern AGENTS_SKILL_LINK = Pattern.compile("^- \\[[^]]+\\]\\(\\.agents/skills/([^/]+)/SKILL\\.md\\)");
    private static final Pattern SECTION_HEADING = Pattern.compile("^#{1,3}\\h");
    private static final Pattern RELATIVE_LINK = Pattern.compile("\\]\\((?!https?:|#|mailto:)([^)#\\s]+)(?:#[^)]*)?\\)");

    @Test
    public void everySkillHasFrontmatterMatchingItsDirectory() throws IOException {
        for (Path skillDir : skillDirectories()) {
            Path skillFile = skillDir.resolve("SKILL.md");
            assertTrue(Files.isRegularFile(skillFile), skillDir + " must contain SKILL.md");
            String frontmatter = frontmatter(skillFile);
            String dirName = skillDir.getFileName().toString();

            Matcher name = NAME.matcher(frontmatter);
            assertTrue(name.find(), skillFile + " frontmatter must declare name");
            assertEquals(name.group(1), dirName, skillFile + " name must match its directory");
            assertTrue(KEBAB_CASE.matcher(dirName).matches(), dirName + " must be lowercase kebab case");

            Matcher description = DESCRIPTION.matcher(frontmatter);
            assertTrue(description.find() && !description.group(1).isBlank(),
                    skillFile + " frontmatter must declare a description");
            assertTrue(description.group(1).length() <= 1024,
                    skillFile + " description must stay within the 1024-character Agent Skills limit");
        }
    }

    @Test
    public void agentsMdListsExactlyTheSkillsOnDisk() throws IOException {
        List<String> lines = Files.readAllLines(repositoryRoot().resolve("AGENTS.md"));
        int section = lines.indexOf("### Available skills");
        assertTrue(section >= 0, "AGENTS.md must contain an 'Available skills' section");

        Set<String> onDisk = skillDirectories().stream()
                .map(dir -> dir.getFileName().toString())
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> listed = new TreeSet<>();
        for (String line : lines.subList(section + 1, lines.size())) {
            if (SECTION_HEADING.matcher(line).find()) {
                break;
            }
            Matcher link = AGENTS_SKILL_LINK.matcher(line);
            if (link.find()) {
                String name = link.group(1);
                assertTrue(listed.add(name), "AGENTS.md lists the skill twice: " + name);
            }
        }

        assertEquals(listed, onDisk, "AGENTS.md 'Available skills' must list every skill under " + SKILLS_DIR);
    }

    @Test
    public void relativeLinksInSkillsResolve() throws IOException {
        List<String> broken = new ArrayList<>();
        try (Stream<Path> files = Files.walk(repositoryRoot().resolve(SKILLS_DIR))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".md")).toList()) {
                Matcher matcher = RELATIVE_LINK.matcher(Files.readString(file));
                while (matcher.find()) {
                    Path target = file.getParent().resolve(matcher.group(1)).normalize();
                    if (!Files.exists(target)) {
                        broken.add(file + " -> " + matcher.group(1));
                    }
                }
            }
        }

        assertTrue(broken.isEmpty(), "Skill links must point at existing files: " + broken);
    }

    @Test
    public void claudeCodeSharesProjectInstructionsAndKeepsSkillBridgeLocal() throws IOException {
        Path root = repositoryRoot();
        List<String> instructions = Files.readAllLines(root.resolve("CLAUDE.md"));
        assertTrue(!instructions.isEmpty() && "@AGENTS.md".equals(instructions.get(0)),
                "CLAUDE.md must begin by importing AGENTS.md");
        assertTrue(Files.readAllLines(root.resolve(".gitignore")).contains("/.claude/skills"),
                ".gitignore must keep the optional .claude/skills bridge local");
    }

    private static List<Path> skillDirectories() throws IOException {
        try (Stream<Path> children = Files.list(repositoryRoot().resolve(SKILLS_DIR))) {
            return children.filter(Files::isDirectory).sorted().toList();
        }
    }

    private static String frontmatter(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file);
        assertTrue(!lines.isEmpty() && "---".equals(lines.get(0)), file + " must start with YAML frontmatter");
        List<String> remaining = lines.subList(1, lines.size());
        int end = remaining.indexOf("---");
        assertTrue(end >= 0, file + " frontmatter must be closed with ---");
        return String.join("\n", remaining.subList(0, end));
    }

    private static Path repositoryRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("pom.xml"))
                    && Files.isDirectory(current.resolve("easy-postman-app"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Cannot locate repository root");
    }
}
