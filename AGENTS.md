# Working on Kombu

Kombu is developed spec-first with OpenSpec. The project context (product, fixed decisions, design rules R1–R7, module layout) is in `openspec/config.yaml`; read it before proposing or implementing anything.

If a `private/` folder exists locally, it holds the maintainer's German planning documents (for example `private/SPEC.de.md`). Use them as background context, but never commit them, never quote personal details from them in code, specs or commit messages, and never move content from them into tracked files without translating and anonymizing it. The folder is git-ignored.

## Ground rules

- Plan every larger feature as an OpenSpec change (`/openspec-propose`, then apply, then archive). Do not start implementation without an approved change.
- Write code, comments, commit messages, docs and specs in English.
- Never put user-visible text in code. Use string resources: English in `values/`, German in `values-de/`.
- Never commit anything personal: no server URLs, account names, credentials, store names or private recipes.
- Do not add dependencies on Google Play Services. Every new dependency needs a license compatible with GPL-3.0-or-later.
- Never overwrite user data silently. Sync and bulk operations must detect conflicts and let the user decide.
- Keep parsers and API clients in pure Kotlin modules without Android dependencies, and cover them with tests.

## Branches and releases

Kombu has two strands: `dev` for ongoing work and `main` for reviewed states that become stable releases. Only stable releases need the maintainer's approval. AI agents follow these rules (see the release section of CONTRIBUTING.md and design D8 of the `app-updates` change):

- Commit and push only to `dev`.
- Publish a dev release (an annotated tag `v<major>.<minor>.<patch>-dev.<n>` on `dev`) only when three things hold:
  - CI is green on that commit;
  - a code review at level high covers everything since the previous dev tag;
  - every important finding is fixed or rejected with a reason.

  The tag message summarizes the review: its level, its findings and what became of them.
- Merge `dev` into `main` only by a pull request with green CI, with a merge commit, and only at a commit that carries a dev tag.
- After such a merge, you may push the stable tag `v<major>.<minor>.<patch>` on `main`. Never approve a run in the GitHub environment `release`: that approval is the maintainer's alone and is what publishes a stable release.
