/* @plugin
{
  "id": "my.first.mod",
  "name": "My first mod",
  "version": "1.0",
  "author": "Me",
  "description": "Example mod: its own panel, reacting to words, custom suggestions and storage",
  "icon": "🚀",
  "permissions": ["read_text"],
  "layouts": {
    "symbols2": [
      ["~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"],
      ["£", "€", "$", "¥", "^", "°", "=", "{", "}", "\\"],
      ["{page}", "%", "©", "®", "™", { "label": "λ", "action": "lambda" }, "[", "]", "{backspace}"]
    ]
  }
}
*/

// The manifest above is ordinary plugin JSON: it can use everything from PLUGINS.md
// (actions, shortcuts, symbols, theme, skin, settings, layouts, icons, languages…).
// Below is the script. It runs in a sandbox with the kb object, console and setTimeout/setInterval.

// The typed word counter is kept between launches
var stats = kb.storage.get("stats", { words: 0 });

// 1. An event after every typed word (needs the read_text permission)
kb.on("word", function (e) {
  stats.words++;
  if (stats.words % 10 === 0) kb.storage.set("stats", stats);
});

// 2. Custom suggestions: while you type “thx”, options appear at the sides of the suggestion bar
kb.on("suggest", function (e) {
  if (e.word.toLowerCase() === "thx") return ["thank you very much", "thanks a lot"];
});

// 3. Replacement while typing: two periods in a row become an ellipsis
kb.on("key", function (e) {
  if (e.text === "." && kb.textBefore(1) === ".") {
    kb.deleteBefore(1);
    return "…";            // return a string to type it instead of the letter; return false to cancel the key press
  }
});

// 4. Your own panel: render() returns a list of elements, kb.refresh() redraws it
kb.addPanel({
  id: "main",
  title: "My mod",
  icon: "🚀",
  render: function () {
    return [
      { type: "text", text: "Words typed: " + stats.words, size: 18, bold: true },
      { type: "row", children: [
        { type: "button", text: "Date", icon: "@date", onClick: function () { kb.commit(new Date().toLocaleDateString()); } },
        { type: "button", text: "Reset", icon: "@refresh", onClick: function () {
          stats.words = 0;
          kb.storage.set("stats", stats);
          kb.refresh();
        } }
      ] },
      { type: "grid", items: ["😀", "🔥", "👍", "❤️", "🎉", "🤔"], onClick: function (item) { kb.commit(item); } }
    ];
  }
});

// 5. A command for your own key: the λ key in the layout above runs it
kb.addCommand("lambda", function () { kb.commit("λ"); });

console.log("My mod is loaded");
