# Calculator

The search field can be used as a calculator. Just type any mathematical expression into the search bar and you'll get the result.

Internally, the calculator uses [EvalEx](https://ezylang.github.io/EvalEx/) (Apache-2.0). Common scientific input still works: `sqrt`, `sin(pi/2)`, `log(10,100)`, `5!`, `max`. Refer to the [EvalEx function list](https://ezylang.github.io/EvalEx/references/functions.html) for built-in operators.

## Conversion between DEC, OCT, HEX and BIN

The calculator can convert **positive integers** between their decimal, hexadecimal, octal and binary representation.

- To convert a number from **decimal** to **hexadecimal**, **octal** or **binary**, simply type the number into the search bar.
- To convert a number from **hexadecimal** to **decimal**, prefix the number with `0x`: `0xff`
- To convert a number from **octal** to **decimal**, prefix the number with `0`: `077`
- To convert a number from **binary** to **decimal**, prefix the number with `0b`: `0b11`
