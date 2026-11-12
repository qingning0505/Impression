# Contributing

English | [简体中文](CONTRIBUTING.zh-CN.md)

## Branch naming

Branch from `main` using `<type>/<short-description>`, with lowercase English words and hyphens:

| Prefix | Purpose | Example |
| --- | --- | --- |
| `feature/` | New feature | `feature/wall-label-anchor` |
| `fix/` | Bug fix | `fix/label-offset-after-recenter` |
| `refactor/` | Refactoring without behavior change | `refactor/home-window-layout` |
| `perf/` | Performance improvement | `perf/reduce-draw-calls` |
| `docs/` | Documentation | `docs/readme-quickstart` |
| `test/` | Tests | `test/stage-launch` |
| `build/` | Build and dependencies | `build/agp-8-13` |
| `ci/` | Continuous integration | `ci/add-build-workflow` |
| `chore/` | Maintenance | `chore/update-gitignore` |
| `hotfix/` | Urgent production fix | `hotfix/crash-on-launch` |

Delete the branch after merging into `main`.

## Commit messages

Follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/):

```text
<type>(<scope>): <subject>

[optional body]

[optional footer]
```

- `type`: `feat`, `fix`, `docs`, `style`, `refactor`, `perf`, `test`, `build`, `ci`, `chore`, `revert`
- `scope`: affected module, commonly `app`, `ui`, `stage`, `window`, `spatial`, `editor-asset`, `gradle`, `deps`, `docs`
- `subject`: imperative mood, at most 50 characters, no trailing period
- Breaking changes: use `type(scope)!: subject`, or add `BREAKING CHANGE:` in the body

Examples:

```text
feat(stage): add wall label anchor
fix(window): keep label position after recentering
docs(readme): document emulator setup
```

The repository ships a commit template and a validation hook:

```bash
git config commit.template .gitmessage
git config core.hooksPath .githooks
```

Run both commands after cloning. The `commit-msg` hook rejects messages that do not follow the convention.

## Pre-commit check

```bash
./gradlew assembleDebug
```

## License

The project is licensed under the [Apache License 2.0](LICENSE). By submitting a contribution you agree to license it under the same terms.

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for third-party licenses and attribution notices.
