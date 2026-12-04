# Task 1 report

## Scope

Implemented the ptssfk combined trade-order creation and combined-query recovery mappings, and updated aggregate pre-pay to use the saved transaction-order token with `fundProcessType=DELAY_SETTLE` and without `divideDetail`. The combined pre-pay path no longer requires the old single-collector snapshot or fee-guarantee gate. No refund or divide request mapping was changed.

## Tests and verification

Focused command:

```text
mvn -pl yudao-module-pay/yudao-module-pay-server -Dtest=YeepayPayClientTest test
```

Result: Maven did not reach compilation or test execution because the required reactor snapshots were not installed locally.

```text
Could not resolve dependencies for project cn.iocoder.cloud:yudao-module-pay-server
... yudao-spring-boot-starter-env ... Could not find artifact ... in snapshots
```

Reactor retry:

```text
mvn -pl yudao-module-pay/yudao-module-pay-server -am -Dtest=YeepayPayClientTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Result: the local Maven runtime uses Java 8 while the project targets Java 17. The reactor stopped compiling `yudao-common` with `Fatal error compiling: 无效的目标发行版: 17`.

### RED/GREEN evidence

The requested executable RED run could not be captured because both Maven attempts were blocked before test execution by dependency/JDK setup. The focused tests now assert the confirmed trade-order path and payload, ambiguous-create lookup, child-count validation, token use, `DELAY_SETTLE`, omission of `divideDetail`, missing-token rejection, and the existing complete `prePayTn` mapping. GREEN remains unverified for the same environment reason.

## Self-review

- The create request retains the caller-provided stable main `orderId`, parent merchant number, and serialized child detail.
- Only transport exceptions from create trigger read-only combined-query recovery. The original create exception is propagated if the lookup does not establish a successful order with a token.
- Child count is limited to 1–30, matching the project solution's business maximum.
- Unified pre-pay uses the configured mini-program AppID, existing openId parsing, and existing complete `prePayTn` parser.
- The requested GREEN test run and runtime verification remain pending until Java 17 and the reactor dependencies are available locally.
