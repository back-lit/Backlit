# Translating Backlit

Every text of the app is in one file per language, such as `de.po` for German or `pt_BR.po` for Portuguese in Brazil. You don't need to build the app, and you don't have to finish: whatever is missing is shown in English.

1. Open the language's file. If there is none, copy `backlit.pot` and name the copy after your language's code, or run `python3 languages/collect.py de`.
2. Fill in each `msgstr`. [Poedit](https://poedit.net) and most other translation tools open these files, or use any text editor.
3. Send it as a pull request.

A few things to know:

- `{1}`, `{2}` and `{n}` stand for something the app fills in, such as a title or a number. Keep them, in any order. The line that starts with `#.` says what each one is.
- Texts with a `msgid_plural` depend on a count. There is one `msgstr` for each way your language counts.
- Short texts that start with a small letter follow a name or stand under a number, as in "Mira **finished**" or "12 **hours played**".
- The lists of plain words, such as `theme dark light`, are what someone might type to find a setting. Use the words people would type in your language.
- Names such as Steam and Game Pass stay as they are.
- Please write or check the text yourself. A machine translation nobody has read is worse than English.

After changing a text in the code, run `python3 languages/collect.py`. It updates `backlit.pot` and every language. With `--check` it only says whether something is out of date or wrong.
