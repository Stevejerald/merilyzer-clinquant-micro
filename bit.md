# CiniQuant Micro to PC Data Frame

## Communication Frame Structure

| Frame Sequence | Data | Description |
|---|---|---|
| 1 | AA | SOF (Start of Frame) |
| 2 | Test Name | Test Code |
| 3 | Unit | Unit Code |
| 4-9 | 6 Digit Patient ID | Example: 000012 |
| 10-13 | 4 Digit Result | Result Value |
| 14-17 | 4 Digit REF-H | High Reference Value |
| 18-21 | 4 Digit REF-L | Low Reference Value |
| 22 | 0xF5 | EOF (End of Frame) |

---

# Test Name Codes

| Test Name | Code |
|---|---|
| ALP | 1 |
| ALT | 2 |
| AMY | 3 |
| AST | 4 |
| CHO | 5 |
| CKMB | 6 |
| CKNAC | 7 |
| GGT | 8 |
| GLU | 9 |
| LDH | 10 |
| TRIG | 11 |
| UREA | 12 |
| URIC-ACID | 13 |
| ALB | 14 |
| TBIL | 15 |
| CAL-A | 16 |
| CAL-O | 17 |
| CHL | 18 |
| CREAT | 19 |
| DBIL | 20 |
| HDL | 21 |
| PHO | 22 |
| TP | 23 |
| MICRO PROTEIN | 24 |
| HBA1C | 25 |
| ASO LATEX | 26 |
| CRP LATEX | 27 |
| RF LATEX | 28 |
| D DIMER | 29 |
| DYE340 | 30 |
| DYE505 | 31 |
| DYE620 | 32 |

---

# Unit Codes

| Unit | Code |
|---|---|
| g/L | 0 |
| ug/dL | 1 |
| mmol/L | 2 |
| U/L | 3 |
| mg/dL | 4 |
| umol/L | 5 |
| mg/L | 6 |
| g/dL | 7 |
| nmol/L | 8 |
| U/ml | 9 |
| ng/ml | 10 |
| ug/ml | 11 |
| ug% | 12 |
| mEq/L | 13 |
| % | 14 |
| NULL | 15 |

---

# Suggested Serial Communication Settings

> Note: The PDF does not mention baud rate, parity, stop bits, or data bits.

Typical analyzer settings to test:

- Baud Rate: 9600
- Data Bits: 8
- Parity: None
- Stop Bits: 1
- Flow Control: None

Common shorthand:

```text
9600 8N1