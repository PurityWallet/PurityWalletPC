# TASK-030: Write the log to the configured home when -l and -d are combined

REQ-019. `SparrowWallet.main` applied `-l` before `-d`. Applying the level requests the root logger, which starts logback and resolves `appDir` while `puritywallet.home` is still unset, so the log went to the default state directory while Help > Show Log File looked in the configured home.

## Scope

- [x] Add a regression test that launches the application in its own JVM with `-l INFO -d <home> -n testnet` (testnet exits before startup) and expects `puritywallet.log` in the configured home and not in the default one.
- [x] Set the home property before applying the log level.
- [x] Leave the drongo and lark sources unchanged.

## Validation

Before the fix the new test failed with no log in the configured home. With Temurin 25.0.5.1+2 on Linux it passes, and `./gradlew :test` runs 607 tests with 7 skips and no failures. `DbPersistenceTest.walletNamePunctuation` needs a UTF-8 locale for its non-ASCII wallet name, so the run used `LANG=C.UTF-8`. `python3 src/test/packaging_test.py` passes all 25 checks. Desktop tests were not run here; PR CI runs them.
