# 协作约定

[English](CONTRIBUTING.md) | 简体中文

## 分支命名

从 `main` 切出，使用 `<类型>/<简短描述>`，描述用小写英文和连字符：

| 前缀 | 用途 | 示例 |
| --- | --- | --- |
| `feature/` | 新功能 | `feature/wall-label-anchor` |
| `fix/` | 缺陷修复 | `fix/label-offset-after-recenter` |
| `refactor/` | 不改变行为的重构 | `refactor/home-window-layout` |
| `perf/` | 性能优化 | `perf/reduce-draw-calls` |
| `docs/` | 文档 | `docs/readme-quickstart` |
| `test/` | 测试 | `test/stage-launch` |
| `build/` | 构建与依赖 | `build/agp-8-13` |
| `ci/` | 持续集成 | `ci/add-build-workflow` |
| `chore/` | 杂项维护 | `chore/update-gitignore` |
| `hotfix/` | 线上紧急修复 | `hotfix/crash-on-launch` |

合并进 `main` 后删除功能分支。

## 提交信息

遵循 [Conventional Commits](https://www.conventionalcommits.org/zh-hans/v1.0.0/)：

```text
<type>(<scope>): <subject>

[可选正文]

[可选脚注]
```

- `type`：`feat`、`fix`、`docs`、`style`、`refactor`、`perf`、`test`、`build`、`ci`、`chore`、`revert`
- `scope`：受影响模块，常用 `app`、`ui`、`stage`、`window`、`spatial`、`editor-asset`、`gradle`、`deps`、`docs`
- `subject`：祈使句，不超过 50 个字符，结尾不加句号
- 不兼容变更：使用 `type(scope)!: subject`，或在正文写 `BREAKING CHANGE:`

示例：

```text
feat(stage): 增加墙面标签锚点
fix(window): 修复重置视角后标签偏移
docs(readme): 补充模拟器运行步骤
```

仓库已配置提交模板和校验钩子：

```bash
git config commit.template .gitmessage
git config core.hooksPath .githooks
```

新克隆仓库后执行上面两条命令即可启用。`commit-msg` 钩子会拒绝不符合规范的信息。

## 提交前检查

```bash
./gradlew assembleDebug
```

## 许可证

项目使用 [Apache License 2.0](LICENSE)。提交即表示同意以同一许可证分发贡献。

第三方组件的许可证与归属声明见 [THIRD_PARTY_NOTICES.zh-CN.md](THIRD_PARTY_NOTICES.zh-CN.md)。
