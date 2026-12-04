#!/usr/bin/env python3
"""
Lightweight static sanity checker for the Kotlin codebase.

The authoring sandbox has no JDK/Android SDK and no route to Google Maven, so the
project cannot be compiled there. This script mechanically catches the mistakes
that most often break a Kotlin/Compose build:

 1. `import com.aicattalk...` must resolve to a declaration that exists;
 2. `CoreType.member` accesses (against core:model / domain) must exist,
    accounting for nested types, companion members, extensions and enum built-ins;
 3. stale/renamed symbols must not remain;
 4. braces and parentheses must balance per file;
 5. duplicate top-level declaration names inside the same package;
 6. every cross-module import is backed by a Gradle `project(...)` dependency;
 7. the sound catalogue matches the shipped WAV assets (ids, paths, durations).

It is a net, not a compiler.
"""
from __future__ import annotations

import os
import re
import sys
from collections import defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# Produced by the Android Gradle Plugin; never present in the source tree.
GENERATED_SYMBOLS = {"BuildConfig", "R", "Manifest", "BuildConfigDefaults"}

TYPE_WORDS = r"(?:public|internal|private|abstract|open|sealed|data|value|enum|annotation|inner|actual|expect)"


def strip_ok(_line: str) -> bool:
    return True
DECL_RE = re.compile(
    rf"^(?P<indent>\s*)(?P<annos>(?:@\w+(?:\([^)]*\))?\s*)*)"
    rf"(?:(?:{TYPE_WORDS})\s+)*"
    rf"(?P<kind>class|interface|object|fun|val|var|constructor)\s+"
    rf"(?:<[^>]+>\s*)?(?P<name>[A-Za-z_][A-Za-z0-9_]*)"
)
EXT_FUN_RE = re.compile(
    r"^\s*(?:(?:public|internal|private|override|open|suspend|inline|operator|infix)\s+)*fun\s+"
    r"(?:<[^>]+>\s*)?([A-Z][A-Za-z0-9_]*(?:<[^>]*>)?)\.([A-Za-z_][A-Za-z0-9_]*)"
)
IMPORT_RE = re.compile(r"^import (com\.aicattalk\.[\w.]+)")
ENUM_ENTRY_RE = re.compile(r"^\s*([A-Z][A-Z0-9_]{1,})\s*(?:\(|,|;|$|\{)")
BUILTIN = {"valueOf", "values", "entries", "name", "ordinal", "copy", "equals", "hashCode",
           "toString", "compareTo", "declaringJavaClass", "Companion", "invoke",
           "success", "retry", "failure"}


def kotlin_files():
    for base, dirs, files in os.walk(ROOT):
        if "/.git" in base or "/build/" in base:
            continue
        for f in files:
            if f.endswith(".kt"):
                yield os.path.join(base, f)


PACKAGE_MODULES = {
    "com.aicattalk.core.model": "core/model",
    "com.aicattalk.domain": "domain",
    "com.aicattalk.data": "data",
    "com.aicattalk.core.audio": "core/audio",
    "com.aicattalk.core.ai": "core/ai",
    "com.aicattalk.core.database": "core/database",
    "com.aicattalk.core.datastore": "core/datastore",
    "com.aicattalk.core.common": "core/common",
    "com.aicattalk.core.designsystem": "core/designsystem",
}


def check_module_dependencies() -> list[str]:
    """Every cross-module import must be backed by a declared Gradle dependency.

    This catches the classic Android build break: code compiles in the IDE's
    "import anything" model but `./gradlew assemble` fails with unresolved
    reference because the module never declared `implementation(project(...))`.
    """
    import re as _re
    from pathlib import Path

    root = Path(ROOT)
    modules = ["app", "domain", "data"]
    for parent in ("core", "feature"):
        base = root / parent
        if base.is_dir():
            modules += [f"{parent}/{d.name}" for d in sorted(base.iterdir())
                        if (d / "build.gradle.kts").is_file()]

    problems: list[str] = []
    for module in modules:
        gradle = root / module / "build.gradle.kts"
        if not gradle.is_file():
            continue
        text = gradle.read_text(encoding="utf-8")
        declared = {m.replace(":", "/") for m in _re.findall(r'project\(":([\w:]+)"\)', text)}
        src = root / module / "src"
        if not src.is_dir():
            continue
        for kt in src.rglob("*.kt"):
            rel = kt.relative_to(root).as_posix()
            for line in kt.read_text(encoding="utf-8").splitlines():
                if not line.startswith("import com.aicattalk"):
                    continue
                for prefix, target in PACKAGE_MODULES.items():
                    if line.startswith(f"import {prefix}"):
                        if target != module and target not in declared:
                            problems.append(
                                f"{rel}: imports {prefix} but {module}/build.gradle.kts "
                                f"does not declare project(':{target.replace('/', ':')}')"
                            )
                        break
    return sorted(set(problems))


def check_sound_catalog() -> list[str]:
    """Every catalog entry must point at a real asset, and declare its true length.

    The UI trusts `durationMs` for layout hints and the player refuses to fake
    playback, so a stale entry is a visible bug rather than a silent one — but a
    stale entry is still a bug.
    """
    import re as _re
    import wave

    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    catalog = os.path.join(
        root, "core/audio/src/main/kotlin/com/aicattalk/core/audio/assets/CatSoundCatalog.kt")
    assets_dir = os.path.join(root, "app/src/main/assets")
    if not os.path.isfile(catalog):
        return [f"missing catalogue file {catalog}"]

    text = open(catalog, encoding="utf-8").read()
    entries = _re.findall(
        r'SoundAsset\("([^"]+)",\s*"[^"]*",\s*[\w.]+,\s*[\w.]+,\s*\n\s*"\$BASE/([^"]+)",\s*(\d+)',
        text)
    problems: list[str] = []
    seen: set[str] = set()
    for asset_id, relative, declared_ms in entries:
        if asset_id in seen:
            problems.append(f"CatSoundCatalog: duplicate id '{asset_id}'")
        seen.add(asset_id)
        path = os.path.join(assets_dir, "cat_sounds", relative)
        if not os.path.isfile(path):
            problems.append(f"CatSoundCatalog: '{asset_id}' -> cat_sounds/{relative} does not exist")
            continue
        try:
            with wave.open(path) as wav:
                actual_ms = round(1000 * wav.getnframes() / wav.getframerate())
        except wave.Error as exc:  # pragma: no cover - defensive
            problems.append(f"CatSoundCatalog: '{asset_id}' is not a readable WAV ({exc})")
            continue
        if abs(actual_ms - int(declared_ms)) > 100:
            problems.append(
                f"CatSoundCatalog: '{asset_id}' declares {declared_ms} ms but the clip is "
                f"{actual_ms} ms")
    if not entries:
        problems.append("CatSoundCatalog: no SoundAsset entries parsed (regex drift?)")

    on_disk = {
        name[:-4] for name in os.listdir(os.path.join(assets_dir, "cat_sounds"))
        if name.endswith(".wav")
    }
    for orphan in sorted(on_disk - seen):
        problems.append(f"cat_sounds/{orphan}.wav is not referenced by CatSoundCatalog")
    return problems


def check_string_resources() -> list[str]:
    """`R.string.foo` must exist in res/values/*.xml, or the module will not compile."""
    import re as _re

    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    declared: set[str] = set()
    # String resources can live in ANY module's res/values (a feature module may
    # not reference :app's R class), so collect them all.
    for parent in ("app", "feature", "core", "data", "domain"):
        base = os.path.join(root, parent)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            if f"{os.sep}build{os.sep}" in dirpath:
                continue
            if not dirpath.endswith(os.path.join("res", "values")):
                continue
            for xml in files:
                if xml.endswith(".xml"):
                    text = open(os.path.join(dirpath, xml), encoding="utf-8").read()
                    declared |= set(_re.findall(r'<string\s+name="([^"]+)"', text))

    used: set[str] = set()
    for parent in ("app", "feature", "core", "data"):
        base = os.path.join(root, parent)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            if f"{os.sep}build{os.sep}" in dirpath:
                continue
            for name in files:
                if name.endswith(".kt"):
                    text = open(os.path.join(dirpath, name), encoding="utf-8").read()
                    used |= set(_re.findall(r"\bR\.string\.(\w+)", text))

    problems = [f"R.string.{name} is used in code but not declared in res/values"
                for name in sorted(used - declared)]

    # Resource merging fails the build when two modules define the same string id
    # and :app depends on both (e.g. a feature module and :app itself).
    decl_count: dict[str, list[str]] = {}
    for parent in ("app", "feature", "core", "data"):
        base = os.path.join(root, parent)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            if f"{os.sep}build{os.sep}" in dirpath:
                continue
            if not dirpath.endswith(os.path.join("res", "values")):
                continue
            for xml in files:
                if not xml.endswith(".xml"):
                    continue
                full = os.path.join(dirpath, xml)
                text = open(full, encoding="utf-8").read()
                for name in _re.findall(r'<string\s+name="([^"]+)"', text):
                    decl_count.setdefault(name, []).append(os.path.relpath(full, root))
    # XML string-resource syntax that aapt2 rejects. Kotlin escaping does not apply
    # to resources, so `cat\\'s` is a literal backslash and fails the build, and a
    # bare apostrophe is also an error unless the whole value is double-quoted.
    for parent in ("app", "feature", "core", "data"):
        base = os.path.join(root, parent)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            if f"{os.sep}build{os.sep}" in dirpath:
                continue
            if not dirpath.endswith(os.path.join("res", "values")):
                continue
            for xml in files:
                if not xml.endswith(".xml"):
                    continue
                full = os.path.join(dirpath, xml)
                rel = os.path.relpath(full, root)
                text = open(full, encoding="utf-8").read()
                for body_match in _re.finditer(
                    r'<string\s+name="([^"]+)"[^>]*>(.*?)</string>', text, _re.S
                ):
                    name, body = body_match.group(1), body_match.group(2)
                    if "\\'" in body:
                        problems.append(
                            f"{rel}: string `{name}` contains `\\'` - backslashes are "
                            f"not escapes in XML; quote the value or use \\'")
                    quoted = body.startswith('"') and body.rstrip().endswith('"')
                    bare = body.replace('\\"', "")
                    if "'" in bare and not quoted:
                        problems.append(
                            f"{rel}: string `{name}` has an unescaped apostrophe "
                            f"(aapt2 error); wrap the value in double quotes or use \\'")
                    if "&" in body and not _re.search(r"&(amp|lt|gt|quot|apos|#\d+);", body):
                        problems.append(f"{rel}: string `{name}` has a bare `&`")
                    if "<" in body:
                        problems.append(f"{rel}: string `{name}` has a bare `<`")

    for name, owners in sorted(decl_count.items()):
        if len(owners) > 1:
            problems.append(
                f"string `{name}` is declared in {len(owners)} modules "
                f"({', '.join(owners)}) - resource merging will fail")

    # Using `R.string.*` without importing some R means the symbol is unresolved.
    for parent in ("app", "feature", "core", "data", "domain"):
        base = os.path.join(root, parent)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            if f"{os.sep}build{os.sep}" in dirpath:
                continue
            for name in files:
                if not name.endswith(".kt"):
                    continue
                path = os.path.join(dirpath, name)
                text = open(path, encoding="utf-8").read()
                if "R.string." not in text:
                    continue
                if not _re.search(r"^import \S+\.R$", text, _re.MULTILINE):
                    rel = os.path.relpath(path, root)
                    problems.append(
                        f"{rel}: uses R.string but never imports an R class")

    # A feature/core/data module may not import :app - that is a circular dependency
    # and would not compile. String resources must live in the module that uses them.
    for parent in ("feature", "core", "data", "domain"):
        base = os.path.join(root, parent)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            if f"{os.sep}build{os.sep}" in dirpath:
                continue
            for name in files:
                if name.endswith(".kt"):
                    path = os.path.join(dirpath, name)
                    text = open(path, encoding="utf-8").read()
                    if "import com.aicattalk.app.R" in text:
                        rel = os.path.relpath(path, root)
                        problems.append(
                            f"{rel}: imports com.aicattalk.app.R, but {parent}/* "
                            f"cannot depend on :app")
    return problems


def check_bindings_injectable() -> list[str]:
    """`@Binds fun bindX(impl: X)` requires X to be injectable.

    A class counts as injectable when it has an `@Inject` constructor, or is a
    Hilt `@HiltViewModel`-style class annotated at class level. `@Binds` to a type
    Hilt cannot construct is a runtime `MissingBinding` -> instant crash on the
    first screen that needs it, and Kotlin will not warn.
    """
    import re as _re

    root = ROOT
    problems: list[str] = []
    bound: dict[str, str] = {}
    injectable: set[str] = set()

    for parent in ("app", "domain", "data", "core", "feature"):
        base = os.path.join(root, parent)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            if f"{os.sep}build{os.sep}" in dirpath:
                continue
            for name in files:
                if not name.endswith(".kt"):
                    continue
                path = os.path.join(dirpath, name)
                text = open(path, encoding="utf-8").read()
                for m in _re.finditer(r"@Binds\s*(?:@Singleton\s*)?abstract fun \w+\(impl: (\w+)\)", text):
                    bound[m.group(1)] = os.path.relpath(path, root)
                for m in _re.finditer(
                        r"class\s+(\w+)(?:<[^>]*>)?\s*(?:\([^)]*\))?\s*:\s*[^\n{]*", text):
                    pass
                # class-level annotation or @Inject constructor on the same declaration
                for m in _re.finditer(
                        r"class\s+(\w+)(?:<[^>]*>)?[^\n{]*?(@Inject\s+constructor|\bconstructor)",
                        text, _re.DOTALL):
                    if "Inject" in m.group(2):
                        injectable.add(m.group(1))
                for m in _re.finditer(r"class\s+(\w+)(?:<[^>]*>)?\s*\(", text):
                    # `class X(` may be followed by a separate `@Inject` on the ctor
                    tail = text[m.end():m.end() + 400]
                    if "@Inject" in tail.split(")")[0]:
                        injectable.add(m.group(1))
                for m in _re.finditer(r"@Inject\s+lateinit\s+var\s+(\w+)", text):
                    pass
                # Secondary constructor form:
                #   class X(...) : Y {  @Inject constructor() : this(...) }
                for m in _re.finditer(
                        r"class\s+(\w+)[^{]*\{[^}]*?@Inject\s+constructor\s*\(",
                        text):
                    injectable.add(m.group(1))

    for name, where in sorted(bound.items()):
        if name not in injectable:
            problems.append(
                f"{where}: @Binds binds {name}, which has no @Inject constructor "
                f"(Hilt would fail with MissingBinding at runtime)")
    return problems


def check_duplicate_bindings() -> list[str]:
    """A type must not be both @Inject-constructible and @Provides-supplied.

    Hilt fails the whole build with `DuplicateBindings` when it has two ways to
    create the same key, and the message points at generated code, so this is
    worth catching before it reaches Gradle.
    """
    import re as _re

    provided: dict[str, str] = {}
    injectable: dict[str, str] = {}

    for parent in ("app", "data", "core", "feature", "domain"):
        base = os.path.join(ROOT, parent)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            if f"{os.sep}build{os.sep}" in dirpath:
                continue
            for name in files:
                if not name.endswith(".kt"):
                    continue
                path = os.path.join(dirpath, name)
                rel = os.path.relpath(path, ROOT)
                text = open(path, encoding="utf-8").read()
                for m in _re.finditer(
                        r"@Provides[\s\S]{0,300}?fun\s+(\w+)\([^)]*\)\s*:\s*([\w.]+)", text):
                    provided.setdefault(m.group(2).split(".")[-1], rel)
                for m in _re.finditer(r"class\s+(\w+)(?:<[^>]*>)?\s*@Inject\s+constructor", text):
                    injectable.setdefault(m.group(1), rel)

    duplicates = sorted(set(provided) & set(injectable))
    return [
        f"{provided[name]}: {name} is both @Provides-bound and @Inject-constructible "
        f"(Hilt DuplicateBindings); keep exactly one"
        for name in duplicates
    ]


def check_design_tokens() -> list[str]:
    """Brand colours / extra theme values must exist in the design system.

    These are plain Kotlin objects, so a typo is a compile error — but the names
    live in a different module and are easy to get wrong when adding a screen.
    """
    import re as _re

    colours = os.path.join(
        ROOT, "core/designsystem/src/main/kotlin/com/aicattalk/core/designsystem/theme/Color.kt")
    theme = os.path.join(
        ROOT, "core/designsystem/src/main/kotlin/com/aicattalk/core/designsystem/theme/Theme.kt")
    if not (os.path.isfile(colours) and os.path.isfile(theme)):
        return []
    defined = set(_re.findall(
        r"\bval\s+(\w+)\s*(?::\s*\w+\s*)?=", open(colours, encoding="utf-8").read()))
    extras_block = open(theme, encoding="utf-8").read()
    match = _re.search(r"data class CatTalkExtraColors\(([\s\S]*?)\)\n", extras_block)
    extras = set(_re.findall(r"\bval\s+(\w+)", match.group(1))) if match else set()

    problems: list[str] = []
    for parent in ("app", "feature", "core/designsystem"):
        base = os.path.join(ROOT, parent)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            if f"{os.sep}build{os.sep}" in dirpath:
                continue
            for name in files:
                if not name.endswith(".kt"):
                    continue
                path = os.path.join(dirpath, name)
                rel = os.path.relpath(path, ROOT)
                text = open(path, encoding="utf-8").read()
                for m in _re.finditer(r"CatTalkColors\.(\w+)", text):
                    # `LocalCatTalkColors.current` contains the same token; skip it.
                    if m.group(1) == "current" and text[max(0, m.start() - 5):m.start()].endswith("Local"):
                        continue
                    if m.group(1) not in defined:
                        problems.append(
                            f"{rel}: CatTalkColors.{m.group(1)} is not declared in Color.kt")
                if extras:
                    for m in _re.finditer(r"\bextras\.(\w+)", text):
                        if m.group(1) not in extras:
                            problems.append(
                                f"{rel}: extras.{m.group(1)} is not a CatTalkExtraColors field")
    return sorted(set(problems))


def check_version_catalog() -> list[str]:
    """Catch version-catalog mistakes that only surface when Gradle resolves deps.

    Learned the hard way twice in CI:
      · `androidx.test:rules` was pinned to `androidxTestRunner` (1.6.2). That
        artifact has its own release line and no 1.6.x, so every androidTest
        classpath failed to resolve — and the failure only appeared at lint time.
      · a declared-but-unused artifact still costs a full resolution cycle.
    """
    import re as _re

    path = os.path.join(ROOT, "gradle/libs.versions.toml")
    if not os.path.isfile(path):
        return []
    text = open(path, encoding="utf-8").read()
    versions = dict(_re.findall(r'^([\w.-]+)\s*=\s*"([^"]+)"', text, _re.M))
    libs = {}
    for m in _re.finditer(
        r'^([\w.-]+)\s*=\s*\{\s*module\s*=\s*"([^"]+)"\s*(?:,\s*version\.ref\s*=\s*"([^"]+)")?',
        text, _re.M,
    ):
        libs[m.group(1)] = (m.group(2), m.group(3))

    problems: list[str] = []
    # `rules`/`runner`/`core` under androidx.test release independently, so a
    # version key named after one artifact must never pin another. This exact
    # bug (rules ← androidxTestRunner 1.6.2) broke every androidTest classpath.
    for alias, (coord, ref) in libs.items():
        if not coord.startswith("androidx.test:"):
            continue
        artifact = coord.rsplit(":", 1)[-1]
        m = _re.match(r"androidxTest(\w+)", ref or "")
        if not m:
            continue
        ref_artifact = m.group(1).lower()
        if ref_artifact != artifact.lower():
            problems.append(
                f"gradle/libs.versions.toml: '{coord}' uses '{ref}', which belongs to "
                f"androidx.test:{ref_artifact} — these artifacts release independently")
    return problems


def main() -> int:
    types: dict[str, str] = {}                     # fq -> file
    members: dict[str, set[str]] = defaultdict(set)   # fq -> member names
    nested: dict[str, set[str]] = defaultdict(set)    # fq -> nested type names
    ext: dict[str, set[str]] = defaultdict(set)       # simple type -> extension fn
    top_funs: set[str] = set()
    sources: dict[str, str] = {}

    for path in kotlin_files():
        rel = os.path.relpath(path, ROOT)
        text = open(path, encoding="utf-8").read()
        sources[rel] = text
        m = re.search(r"^package ([\w.]+)", text, re.M)
        pkg = m.group(1) if m else ""
        stack: list[tuple[int, str]] = []   # (indent, fq)
        in_enum = False
        for line in text.splitlines():
            stripped = line.strip()
            if not stripped or stripped.startswith("//") or stripped.startswith("*"):
                continue
            em = ENUM_ENTRY_RE.match(line)
            if em and stack and in_enum and (len(line) - len(line.lstrip())) > stack[-1][0]:
                members[stack[-1][1]].add(em.group(1))
                continue
            ef = EXT_FUN_RE.match(line)
            if ef:
                ext[ef.group(1).split("<")[0]].add(ef.group(2))
                continue
            d = DECL_RE.match(line)
            if not d:
                continue
            indent = len(d.group("indent"))
            while stack and indent <= stack[-1][0] and not stripped.startswith("}"):
                stack.pop()
            if stripped.startswith("}"):
                while stack and indent <= stack[-1][0]:
                    stack.pop()
            kind, name = d.group("kind"), d.group("name")
            parent = stack[-1][1] if stack else pkg
            # a nested declaration only cancels enum-entry mode if it is a type
            if kind in ("class", "interface", "object") and strip_ok(line):
                pass
            fq = f"{parent}.{name}"
            if kind in ("class", "interface", "object"):
                in_enum = False
            if kind in ("class", "interface", "object"):
                if kind == "object" and name == "Companion" and stack:
                    fq = f"{stack[-1][1]}.Companion"
                if stack:
                    nested[parent].add(name)
                types[fq] = rel
                stack.append((indent, fq))
                in_enum = bool(re.search(r"\benum\s+class\b", line))
            elif kind == "fun":
                if stack:
                    members[parent].add(name)
                else:
                    top_funs.add(f"{pkg}.{name}" if pkg else name)
            elif kind in ("val", "var"):
                if stack:
                    members[parent].add(name)
                elif pkg:
                    top_funs.add(f"{pkg}.{name}")
        # companion members surface on the parent
        for fq in list(members):
            if fq.endswith(".Companion"):
                members[fq[: -len(".Companion")]] |= members[fq]

    errors: list[str] = []
    warnings: list[str] = []

    def resolve(fq: str) -> str | None:
        head = fq
        while head:
            if head in types or head in top_funs:
                return head
            if "." not in head:
                break
            head = head.rsplit(".", 1)[0]
        return None

    for rel, text in sources.items():
        for line in text.splitlines():
            m = IMPORT_RE.match(line)
            if not m:
                continue
            fq_import = m.group(1).rstrip(".")
            if fq_import.endswith(".*"):
                continue
            head = resolve(fq_import)
            if head is None:
                simple = fq_import.rsplit(".", 1)[-1]
                # Generated at build time (AGP): BuildConfig, R, Manifest.
                if fq_import.rsplit(".", 1)[-1] in GENERATED_SYMBOLS:
                    continue
                # extension functions / top-level functions are imported by name
                if simple[:1].islower() and any(
                    re.search(rf"\b{re.escape(simple)}\b", t) for t in sources.values()
                ):
                    continue
                warnings.append(f"{rel}: unresolved import {fq_import}")

    # member accesses on pure-layer types
    pure = {fq.rsplit(".", 1)[-1]: fq for fq in list(types) + list(members)
            if fq.startswith(("com.aicattalk.core.model", "com.aicattalk.domain"))}
    for parent, kids in nested.items():
        for kid in kids:
            fq = f"{parent}.{kid}"
            if fq.startswith(("com.aicattalk.core.model", "com.aicattalk.domain")):
                pure.setdefault(kid, fq)
    access = re.compile(r"\b([A-Z][A-Za-z0-9_]*)\.([a-zA-Z_][A-Za-z0-9_]*)")
    for rel, text in sources.items():
        if re.match(r"^(core/model|domain)/", rel):
            continue
        for m in access.finditer(text):
            typ, member = m.groups()
            fq = pure.get(typ)
            if not fq or member in BUILTIN or member in ext.get(typ, set()):
                continue
            if member in nested.get(fq, set()):
                continue
            declared = members.get(fq, set())
            if declared and member not in declared:
                errors.append(f"{rel}: {typ}.{member} not declared in {fq}")


    # `.entries` / `.values()` only exist on enums. Calling them on a plain class
    # is an outright compile error, and it is easy to introduce when a companion
    # list replaces an enum during a refactor.
    enum_like = set()
    plain_class = set()
    for text in sources.values():
        for m in re.finditer(r"\benum\s+class\s+(\w+)", text):
            enum_like.add(m.group(1))
        for m in re.finditer(r"\b(?:data\s+)?class\s+(\w+)", text):
            plain_class.add(m.group(1))
    plain_class -= enum_like
    for rel, text in sources.items():
        for m in re.finditer(r"\b(\w+)\.entries\b", text):
            if m.group(1) in plain_class:
                errors.append(
                    f"{rel}: {m.group(1)}.entries used but {m.group(1)} is a class, not an enum")
        for m in re.finditer(r"\b(\w+)\.values\(\)", text):
            if m.group(1) in plain_class:
                errors.append(
                    f"{rel}: {m.group(1)}.values() used but {m.group(1)} is a class, not an enum")

    for bad in ("PURring", "GREETINGish", "observeAllOnce", "preferredSaound", "androidx.compose.foundation.clickable(onClick"):
        for rel, text in sources.items():
            if bad in text:
                errors.append(f"{rel}: contains stale symbol '{bad}'")

    for rel, text in sources.items():
        if text.count("{") != text.count("}"):
            errors.append(f"{rel}: unbalanced braces {text.count('{')} vs {text.count('}')}")
        if text.count("(") != text.count(")"):
            errors.append(f"{rel}: unbalanced parens {text.count('(')} vs {text.count(')')}")

    # duplicate declarations in the same package
    seen: dict[str, str] = {}
    for fq, rel in types.items():
        if fq in seen and not fq.endswith(".Companion"):
            errors.append(f"duplicate declaration {fq} in {rel} and {seen[fq]}")
        seen[fq] = rel

    errors.extend(check_module_dependencies())
    errors.extend(check_sound_catalog())
    errors.extend(check_string_resources())
    errors.extend(check_bindings_injectable())
    errors.extend(check_duplicate_bindings())
    errors.extend(check_design_tokens())
    errors.extend(check_version_catalog())

    # Undefined local/private helper calls. `suggestedAction(mood, lang)` with no
    # `fun suggestedAction(` anywhere in the file is a hard compile error, and import
    # checking cannot see it. Restricted to names that are (a) lowercase, (b) not
    # Kotlin keywords, (c) not imported into the file, and (d) used as a bare call.
    KOTLIN_KEYWORDS = {
        "if", "else", "when", "while", "for", "do", "try", "catch", "finally", "return",
        "throw", "is", "as", "in", "out", "by", "init", "constructor", "super", "this",
        "object", "class", "interface", "fun", "val", "var", "typealias", "when",
        "typeof", "suspend", "inline", "reified", "crossinline", "noinline",
    }
    KOTLIN_BUILTINS = {
        "emptyList", "listOf", "mapOf", "setOf", "arrayOf", "mutableListOf",
        "mutableMapOf", "mutableSetOf", "listOfNotNull", "emptyMap", "emptySet",
        "arrayListOf", "hashMapOf", "linkedMapOf", "sequenceOf", "intArrayOf",
        "floatArrayOf", "shortArrayOf", "doubleArrayOf", "booleanArrayOf", "byteArrayOf",
        "buildList", "buildMap", "buildSet", "buildString", "content", "require",
        "check", "requireNotNull", "checkNotNull", "error", "TODO", "println", "print",
        "runCatching", "lazy", "repeat", "synchronized", "remember", "rememberSaveable",
        "hiltViewModel", "viewModel", "stringResource", "getString", "colorResource",
        "dimensionResource", "painterResource", "vectorResource", "animateFloatAsState",
        "animateColorAsState", "animateDpAsState", "rememberScrollState", "rememberLazyListState",
        "rememberCoroutineScope", "LaunchedEffect", "DisposableEffect", "SideEffect",
        "derivedStateOf", "produceState", "collectAsState", "collectAsStateWithLifecycle",
        "mutableStateOf", "mutableIntStateOf", "mutableFloatStateOf", "rememberUpdatedState",
        "withContext", "withTimeout", "withTimeoutOrNull", "async", "launch", "delay",
        "flowOf", "channelFlow", "callbackFlow", "supervisorScope", "coroutineScope",
        "measureTimeMillis", "compareValues", "compareBy", "Comparator", "data",
        "runBlocking", "launchWhenStarted", "awaitCancellation", "retryWhen",
        "minOf", "maxOf", "abs", "sqrt", "pow", "round", "floor", "ceil", "exp", "ln",
        "log", "log10", "atan2", "hypot", "coerceIn", "coerceAtLeast", "coerceAtMost",
        "charArrayOf", "lazyOf", "arrayOfNulls", "emptyArray", "mutableStateListOf",
        "rememberMutableStateListOf", "rememberLazyGridState", "Snap", "lerp",
    }
    for rel, text in sources.items():
        defined = set(re.findall(r"\bfun\s+(?:<[^>]*>\s*)?(\w+)\s*\(", text))
        defined |= set(re.findall(r"\bval\s+(\w+)\s*(?::[^=\n]+)?=\s*\{", text))
        candidate_params = set(re.findall(r"\b(\w+)\s*:\s*[\w<>?, .()\[\]]+\s*[,)=]", text))
        imported = {line.strip().rsplit(".", 1)[-1].strip("*; ")
                    for line in text.splitlines() if line.startswith("import ")}
        # local vals/params that hold functions or are lambdas taking one arg
        assigned = set(re.findall(r"\b(?:val|var)\s+(\w+)\s*[:=]", text))
        for m in re.finditer(r"(?<![.\w])([a-z][A-Za-z0-9_]*)\s*\(", text):
            name = m.group(1)
            if (name in defined or name in KOTLIN_KEYWORDS or name in KOTLIN_BUILTINS
                    or name in imported or name in candidate_params or name in assigned):
                continue
            line_start = text.rfind("\n", 0, m.start()) + 1
            prefix = text[line_start:m.start()].strip()
            if prefix.startswith(("fun ", "class ", "object ", "interface ", "@", "//", "*", "import ", "package ")):
                continue
            if prefix.rstrip().endswith(("fun", "val", "var", "override", "private", "internal", "public")):
                continue
            # Skip chained calls whose receiver sits on the previous line
            # (`.putExtra(`, `.addFlags(`), which look bare after a newline.
            j = m.start() - 1
            while j >= 0 and text[j] in " \t\r\n":
                j -= 1
            if j >= 0 and text[j] == ".":
                continue
            # Only report bare statement-position calls (`= helper(`, `return helper(`,
            # or the call opening a line) to keep this low-noise.
            # Assignment / return position only. This is where a missing helper is
            # genuinely a compile error and where receiver-scoped builders (`with(..)`,
            # `NavHost`, `apply`) cannot produce bare calls, so false positives are rare.
            stripped = prefix.rstrip()
            eq_prefix = stripped.endswith("=") and not stripped.endswith(("==", "!=", "<=", ">="))
            if not (eq_prefix or stripped.endswith(("return", "->"))):
                continue
            errors.append(
                f"{rel}: `{name}(` is called but neither declared in this file nor imported")

    # Localisation completeness in RuleBasedInterpreter.tr(...).
    # tr() takes 9 real translations (en, hi, hinglish, es, fr, de, ja, zh, ar).
    # Hinglish must be Latin script - a Devanagari string there means someone
    # copied the Hindi argument, which is exactly the bug this catches.
    interp = next((t for r, t in sources.items()
                   if r.endswith("interpretation/RuleBasedInterpreter.kt")), None)
    if interp:
        def _split_call(text, i0):
            depth, i = 0, i0
            starts = [i0 + 1]
            in_str = esc = False
            while i < len(text):
                c = text[i]
                if in_str:
                    if esc: esc = False
                    elif c == "\\": esc = True
                    elif c == '"': in_str = False
                elif c == '"': in_str = True
                elif c in "([{": depth += 1
                elif c in ")]}":
                    depth -= 1
                    if depth == 0: return starts, i
                elif c == "," and depth == 1: starts.append(i + 1)
                i += 1
            return starts, len(text)

        # Match ANY tr(...) call, not just `tr(lang,`: a call written as
        # `tr(\n  language,` silently skipped the arity check entirely, which is
        # exactly how the "No value passed for parameter 'ar'" error shipped.
        for m in re.finditer(r"\btr\(", interp):
            # Skip the declaration itself (`private fun tr(`) - it has 9 named
            # parameters, not 9 call-site translations.
            if re.search(r"fun\s+$", interp[: m.start()]):
                continue
            starts, close = _split_call(interp, interp.index("(", m.start()))
            if len(starts) != 10:
                errors.append(
                    f"RuleBasedInterpreter.kt: tr(...) at offset {m.start()} has "
                    f"{len(starts)} args, expected 10 (lang + 9 translations)")
                continue
            bounds = starts[1:] + [close]
            args = [
                "".join(re.findall(r'"((?:[^"\\]|\\.)*)"', interp[starts[k]:bounds[k]]))
                for k in range(10)
            ]
            en, hi, hinglish = args[1], args[2], args[3]
            if not (en.strip() and hi.strip() and hinglish.strip()):
                line_no = interp[: m.start()].count("\n") + 1
                errors.append(
                    f"RuleBasedInterpreter.kt:{line_no}: tr(...) argument is empty "
                    f"(en=`{en[:30]}` hi=`{hi[:20]}` hinglish=`{hinglish[:20]}`) - "
                    f"a missing argument is a 'No value passed for parameter' build error")
                continue
            if any("\u0900" <= ch <= "\u097F" for ch in hinglish):
                errors.append(
                    f"RuleBasedInterpreter.kt: Hinglish string contains Devanagari "
                    f"(`{hinglish[:40]}`) - Hinglish is Latin script")
            if not all(a.strip() for a in args[1:]):
                errors.append(f"RuleBasedInterpreter.kt: blank language for `{en[:40]}`")

    # Coroutine builder imports. `scope.launch { }` without
    # `import kotlinx.coroutines.launch` is an unresolved reference, and so is
    # `async`; both are easy to miss because the call looks like a member.
    for rel, text in sources.items():
        if "/src/test/" in rel or "/androidTest/" in rel:
            continue
        for builder, imp in (("launch", "kotlinx.coroutines.launch"),
                             ("async", "kotlinx.coroutines.async")):
            uses = re.search(r"\b[A-Za-z_][\w.()]*\.\s*" + builder + r"\s*[({]", text)
            if not uses:
                continue
            # ActivityResultLauncher.launch / Picker.launch are plain methods.
            if re.search(r"\b(?:picker|launcher|activityResultLauncher|intentLauncher)\s*\.\s*"
                         + builder, text) and builder == "launch" and "coroutine" not in text.lower():
                continue
            if f"import {imp}" not in text and "import kotlinx.coroutines.*" not in text:
                errors.append(
                    f"{rel}: calls `.{builder}{{ }}` but does not import {imp}")

    # The kotlin-serialization COMPILER PLUGIN must be applied to every module that
    # declares @Serializable types: otherwise .serializer() is never generated and
    # the reference is unresolved. The runtime dependency alone is not enough.
    repo_root2 = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    _gradles = {}
    for _dp, _dns, _fns in os.walk(repo_root2):
        if f"{os.sep}build{os.sep}" in _dp or f"{os.sep}.git" in _dp:
            continue
        _dns[:] = [d for d in _dns if d not in (".git", "build")]
        if "build.gradle.kts" in _fns:
            _gradles[_dp] = open(os.path.join(_dp, "build.gradle.kts"), encoding="utf-8").read()
    for rel, text in sources.items():
        if "/src/test/" in rel or "/androidTest/" in rel:
            continue
        if "@Serializable" not in text and ".serializer()" not in text:
            continue
        full = os.path.join(repo_root2, rel)
        owner = os.path.dirname(full)
        while owner and owner not in _gradles and len(owner) > len(repo_root2):
            owner = os.path.dirname(owner)
        gtext = _gradles.get(owner, "")
        if "kotlin.serialization" not in gtext:
            gmod = os.path.relpath(os.path.join(owner, "build.gradle.kts"), repo_root2)
            errors.append(
                f"{rel}: declares @Serializable but {gmod} does not apply the "
                f"kotlin-serialization plugin")

    # Return-type mismatches of the shape that shipped in CloudAiClient:
    #   fun f(): DomainType?  { ... return WireDto(...) }
    # Kotlin rejects it, but it is invisible to name-resolution checks because both
    # types exist. Compare the declared return type with every returned constructor.
    _declared = {}
    for _rel, _text in sources.items():
        for _m in re.finditer(r"\bdata class (\w+)", _text):
            _declared[_m.group(1)] = _rel
    for rel, text in sources.items():
        for m in re.finditer(
            r"\bfun\s+(\w+)\s*\([^)]*\)\s*:\s*([\w.]+\??)\s*\{", text, re.S
        ):
            ret = m.group(2).split(".")[-1].rstrip("?")
            # A nested type (e.g. `Result` declared inside the same class) is a
            # legitimate wrapper around the implemented value, not a mismatch.
            if re.search(r"\b(?:sealed\s+)?(?:interface|class)\s+" + re.escape(ret) + r"\b",
                         text):
                # Genuinely nested (declared inside the enclosing class) - the
                # function returns one of its own wrapper cases, not a foreign type.
                continue
            body_start = m.end()
            # take the function body (balanced braces)
            depth, i = 1, body_start
            while i < len(text) and depth:
                if text[i] == "{":
                    depth += 1
                elif text[i] == "}":
                    depth -= 1
                i += 1
            body = text[body_start : i - 1]
            # Both `return X(...)` and a trailing expression `X(...)` (Kotlin's
            # implicit return) count; the CloudAiClient bug was the trailing form.
            candidates = list(re.finditer(r"\breturn\s+([A-Z]\w*)\s*[({]", body))
            tail = re.search(r"\n\s*([A-Z]\w*)\s*\(", body)
            if tail:
                candidates.append(tail)
            for r in candidates:
                produced = r.group(1)
                if produced == ret:
                    continue
                # Only flag when both sides are known local declarations.
                if ret in _declared and produced in _declared:
                    line_no = text[: m.start()].count("\n") + 1
                    errors.append(
                        f"{rel}:{line_no}: `{m.group(1)}()` returns {produced} but "
                        f"declares {ret} - map between the wire and domain types")

    # `return` inside a default parameter value is prohibited in Kotlin.
    for rel, text in sources.items():
        for m in re.finditer(r"\(\s*(\w+)\s*:\s*[\w<>.?\s]+?\s*=\s*([^)]*)\)", text):
            default = m.group(2)
            if re.search(r"\breturn\b(?!@)", default):
                line_no = text[: m.start()].count("\n") + 1
                errors.append(
                    f"{rel}:{line_no}: `return` used in the default value of "
                    f"`{m.group(1)}` - Kotlin prohibits it; resolve the fallback "
                    f"inside the function body")

    # Sealed-type `when` exhaustiveness: a data class / data object subtype must be
    # matched with `is`, and every subtype must appear when no `else` is present.
    sealed = {}
    for _rel, _text in sources.items():
        for _m in re.finditer(r"sealed\s+(?:interface|class)\s+(\w+)", _text):
            sealed.setdefault(_m.group(1), set())
    for _rel, _text in sources.items():
        for _m in re.finditer(
            r"sealed\s+(?:interface|class)\s+(\w+)[^{]*\{(.*?)\n\s*\}", _text, re.S
        ):
            name, body = _m.group(1), _m.group(2)
            # `data object` subtypes are matched by bare name; `class`/`data class`
            # subtypes require an `is` type test.
            objects = set(re.findall(r"data\s+object\s+(\w+)", body))
            objects |= set(re.findall(r"\bobject\s+(\w+)\s*:", body))
            classes = set(re.findall(r"data\s+class\s+(\w+)", body))
            classes |= set(re.findall(r"\bclass\s+(\w+)\s*\(", body))
            if objects or classes:
                # Nested (indented) declarations are the ones referenced as
                # `Owner.Sub`; top-level sealed types use bare subtype names.
                nested = _m.start() > 0 and _text[_text.rfind("\n", 0, _m.start()) + 1:
                                                  _m.start()].strip() != _text[
                    _text.rfind("\n", 0, _m.start()) + 1: _m.start()].lstrip()
                sealed[name] = (objects, classes)
    for rel, text in sources.items():
        for m in re.finditer(r"when\s*\(([^)]*)\)\s*\{", text):
            subject = m.group(1)
            depth, i = 1, m.end()
            while i < len(text) and depth:
                if text[i] == "{":
                    depth += 1
                elif text[i] == "}":
                    depth -= 1
                i += 1
            block = text[m.end() : i - 1]
            if re.search(r"\belse\s*->", block):
                continue
            for owner, (objects, classes) in sealed.items():
                if not re.search(r"\b" + owner + r"\." + r"\w+", block):
                    continue
                line_no = text[: m.start()].count("\n") + 1
                for sub in sorted(classes):
                    # `is Owner.Sub` or `is Pkg.Owner.Sub` both count.
                    has_is = re.search(
                        r"\bis\s+[\w.]*\b" + owner + r"\." + sub + r"\b", block)
                    # A bare (non-`is`) subclass reference in a branch condition.
                    bare = re.search(
                        r"(?<!is\s)(?<![\w.])\b" + owner + r"\." + sub + r"\b(?!\s*\()",
                        block)
                    if bare and not has_is:
                        errors.append(
                            f"{rel}:{line_no}: `{owner}.{sub}` needs `is` in a when "
                            f"branch - it is a class, not an object")
                    elif not has_is:
                        errors.append(
                            f"{rel}:{line_no}: when on {owner} does not handle "
                            f"`{owner}.{sub}` and has no else branch")

    # A fully-qualified call still needs the import: `androidx.compose.foundation
    # .horizontalScroll(...)` resolved to a package reference, not the function.
    for rel, text in sources.items():
        for m in re.finditer(
            r"\b(androidx\.[a-z0-9_.]+|com\.[a-z0-9_.]+|kotlinx\.[a-z0-9_.]+)\.(\w+)\s*\(",
            text,
        ):
            fq_pkg, fn = m.group(1), m.group(2)
            if not fn[0].isupper():
                # function call: the import must name the function, not the package
                wanted = f"import {fq_pkg}.{fn}"
                if wanted not in text:
                    line_no = text[: m.start()].count("\n") + 1
                    errors.append(
                        f"{rel}:{line_no}: calls `{fq_pkg}.{fn}(` without "
                        f"`{wanted}` - a package reference is not callable")

    # A nullable parameter used as a non-null receiver inside the function body.
    # `fun f(p: T?) { ... p.member ... }` only compiles where it was smart-cast, so
    # any remaining use after a `?:` fallback is a real error.
    for rel, text in sources.items():
        for m in re.finditer(r"\bfun\s+(\w+)\s*\(([^)]*)\)", text):
            params = m.group(2)
            nullable = set(re.findall(r"(\w+)\s*:\s*[\w<>., ]+\?", params))
            if not nullable:
                continue
            # function body
            brace = text.find("{", m.end())
            if brace < 0:
                continue
            depth, i = 1, brace + 1
            while i < len(text) and depth:
                if text[i] == "{":
                    depth += 1
                elif text[i] == "}":
                    depth -= 1
                i += 1
            body = text[brace + 1 : i - 1]
            # the parameter is reassigned to a non-null local if it appears as
            # `val x = param ?: ...`
            for name in nullable:
                # Null checks that satisfy the compiler: elvis, isNullOr*,
                # `if (x == null) return`, `x ?: return`, smart-cast `if (x != null)`.
                null_checked = bool(
                    re.search(r"\b" + name + r"\s*\?:", body)
                    or re.search(r"\b" + name + r"\.(?:isNullOrEmpty|isNullOrBlank)\(\)", body)
                    or re.search(r"\b" + name + r"\s*(?:!=|==)\s*null", body)
                    or re.search(r"\b" + name + r"\s*\?:\s*return", body)
                )
                if re.search(r"\b" + name + r"\s*\?:", body):
                    # resolved via elvis: uses of the bare name after that point are
                    # still the nullable parameter, so flag them.
                    for use in re.finditer(
                        r"(?<![\w.])" + name + r"\s*\.\s*\w+", body[i - brace:] if False else body
                    ):
                        line_no = text[: brace + 1].count("\n") + body[: use.start()].count("\n") + 1
                        errors.append(
                            f"{rel}:{line_no}: `{name}` is nullable here; the elvis "
                            f"fallback must be stored in a local and that local used")
                        break
                elif not null_checked:
                    for use in re.finditer(r"(?<![\w.])" + name + r"\s*\.\s*\w+", body):
                        line_no = text[: brace + 1].count("\n") + body[: use.start()].count("\n") + 1
                        errors.append(
                            f"{rel}:{line_no}: `{name}.` on a nullable parameter "
                            f"with no null check in this function")
                        break

    # X.copyInto(...) requires the destination ARRAY. A common slip is passing the
    # lambda's index (`repeat(3) { one.copyInto(it, pos) }`), which is an Int.
    for rel, text in sources.items():
        if ".copyInto(" not in text:
            continue
        for m in re.finditer(r"\bcopyInto\(\s*(it|index|i)\s*,", text):
            line_no = text[: m.start()].count("\n") + 1
            errors.append(
                f"{rel}:{line_no}: copyInto needs the destination array, got "
                f"`{m.group(1)}` (an index)")

    # @Inject constructors must not take primitives/String: Dagger has no binding
    # for them, so it fails with "cannot be provided without an @Inject
    # constructor". Default values do not help - they are not bindings.
    for rel, text in sources.items():
        if "/src/test/" in rel or "/androidTest/" in rel:
            continue
        for m in re.finditer(r"@Inject\s+constructor\s*\(", text):
            i = text.index("(", m.start())
            depth, j = 1, i + 1
            while j < len(text) and depth:
                if text[j] == "(":
                    depth += 1
                elif text[j] == ")":
                    depth -= 1
                j += 1
            params = text[i + 1 : j - 1]
            prims = re.findall(
                r"(\w+)\s*:\s*(Int|Float|Double|Long|Boolean|String)\b", params)
            if prims:
                line_no = text[: m.start()].count("\n") + 1
                names = ", ".join(a for a, _ in prims)
                errors.append(
                    f"{rel}:{line_no}: @Inject constructor takes non-injectable "
                    f"primitive(s) {names} - Dagger has no binding for them")

    for rel, text in sources.items():
        imports = [line.strip() for line in text.splitlines() if line.startswith("import ")]
        seen_imports: set[str] = set()
        for imp in imports:
            if imp in seen_imports:
                errors.append(f"{rel}: duplicate import `{imp}`")
            seen_imports.add(imp)

    # External-library usage must be declared in that module's build.gradle.kts.
    # Android Gradle does not put project dependencies on the compile classpath
    # transitively for `implementation`, so using e.g. WorkManager from :data while
    # only :app declares it is a compile error that no import check can see.
    # Values are substrings matched against the module's build.gradle.kts, so they
    # follow the version-catalogue alias rather than the Maven coordinate.
    EXTERNAL_PACKAGES = {
        "androidx.work": "work",
        "androidx.core.view": "androidx.core",
        "androidx.core.app": "androidx.core",
        "androidx.core.content": "androidx.core",
        "androidx.hilt.work": "androidx.hilt.work",
        "androidx.room": "androidx.room",
        "androidx.media3": "androidx.media3",
        "com.android.billingclient": "billing",
        "dagger.hilt": "hilt",
        "javax.inject": "javax.inject",
        "com.squareup.okhttp3": "okhttp",
        "org.json": "org.json",
        "com.google.ai.client.generativeai": "generativeai",
        "org.tensorflow.lite": "tflite",
    }
    repo_root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    for mod in ("app", "data", "domain", "core", "feature"):
        base = os.path.join(repo_root, mod)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            if f"{os.sep}build{os.sep}" in dirpath or f"{os.sep}src{os.sep}test" in dirpath:
                continue
            for name in files:
                if not name.endswith(".kt"):
                    continue
                path = os.path.join(dirpath, name)
                # which gradle module owns this file
                _p = os.path.dirname(path)
                gradle = None
                while _p and len(_p) > len(repo_root):
                    candidate = os.path.join(_p, "build.gradle.kts")
                    if os.path.isfile(candidate):
                        gradle = candidate
                        break
                    _p = os.path.dirname(_p)
                if not gradle:
                    continue
                gradle_text = open(gradle, encoding="utf-8").read()
                text = open(path, encoding="utf-8").read()
                for pkg, token in EXTERNAL_PACKAGES.items():
                    if f"import {pkg}" not in text:
                        continue
                    if token not in gradle_text:
                        rel = os.path.relpath(path, repo_root)
                        gmod = os.path.relpath(gradle, repo_root)
                        errors.append(
                            f"{rel}: imports {pkg} but {gmod} does not declare it")

    print(f"scanned {len(sources)} Kotlin files, {len(types)} types, {len(members)} member sets")
    for w in warnings:
        print("WARN ", w)
    for e in errors:
        print("ERROR", e)
    print(f"\n{len(errors)} error(s), {len(warnings)} warning(s)")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
