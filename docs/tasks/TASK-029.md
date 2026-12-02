# TASK-029: Open the PurityWallet log from Help > Show Log File

REQ-019. Help > Show Log File looked for `sparrow.log`, the upstream name, and so reported "Log file unavailable" although logback writes `puritywallet.log`.

## Scope

- [x] Confirm that the logback `appDir` and `Storage.getStateHome()` resolve to the same state directory for PurityWallet's storage identity.
- [x] Add a packaging check that `showLogFile` uses the `FILE` appender's file name under `Storage.getStateHome()` and that `AppController` no longer names `sparrow.log`.
- [x] Open `puritywallet.log` from `showLogFile`, and name it in the transaction fetch error message.
- [x] Leave the drongo and lark sources unchanged.

## Validation

The new packaging check failed on `sparrow.log` before the fix and passes now. `python3 src/test/packaging_test.py` passes all 25 checks.
