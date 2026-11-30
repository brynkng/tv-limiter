// "Will it work on my devices?" check. Each step is a question; each option leads
// to another step or to a result. Options can carry a `device` label and a
// `tested` flag, which the result shows, so untested devices read as "should work".
//
// Sources for the rules:
// - TV Limiter: Android TV or Google TV, Android 8.0 or newer (minSdk 26, leanback
//   required). Tested only on an onn Google TV box so far; the checks each device
//   must pass are in docs/plans/2026-11-29-device-testing-plan.md.
// - TubeGuard browser extension: Chrome, Edge, Brave and Firefox 128+ on Windows
//   and Mac. Safari, Chromebooks and browsers on phones are planned for later
//   (tubeguard docs/plans/2026-11-28-2057-feat-browser-extension-plan.md).
// - TubeGuard parent app: Android first, iPhone after
//   (tubeguard docs/plans/2026-11-25-feat-parent-phone-app-plan.md).
(function (root) {
  "use strict";

  var SOON = "Coming soon";
  var LATER = "Planned for later";

  var STEPS = {
    start: {
      question: "What do you want to check?",
      help: "Check one device at a time. You can add more afterwards and see them all together.",
      options: [
        {
          id: "tv",
          label: "A TV",
          sub: "Daily limits and bedtime on the TV, with TV Limiter",
          next: "tv",
        },
        {
          id: "computer",
          label: "A computer",
          sub: "Time limits on websites for each child, with the TubeGuard browser extension",
          next: "computer",
        },
        {
          id: "parent-phone",
          label: "My own phone, as a parent",
          sub: "Alerts and approving your child's requests, with the TubeGuard parent app",
          next: "parent-phone",
        },
        {
          id: "kid-phone",
          label: "My child's phone or tablet",
          result: "kid-phone",
          device: "Child's phone or tablet",
        },
      ],
    },

    // ---- TVs ----

    tv: {
      question: "What do you watch on?",
      help: "Pick the thing that runs your apps. If you plug a box or stick into the TV, pick the box.",
      options: [
        {
          id: "google-tv-device",
          label: "Google TV Streamer or Chromecast with Google TV",
          next: "tv-computer",
          device: "Google TV Streamer or Chromecast",
        },
        {
          id: "built-in",
          label: "A TV with Google TV or Android TV built in",
          sub: "Many Sony, TCL, Hisense, Philips, Sharp and Toshiba TVs",
          next: "builtin-kind",
          device: "TV with Google TV or Android TV",
        },
        {
          id: "shield",
          label: "NVIDIA Shield",
          next: "tv-computer",
          device: "NVIDIA Shield",
        },
        {
          id: "onn",
          label: "onn Google TV box",
          sub: "Sold at Walmart",
          next: "tv-computer",
          device: "onn Google TV box",
          tested: true,
        },
        {
          id: "android-box",
          label: "Xiaomi Mi Box or another Android TV box",
          next: "box-kind",
          device: "Android TV box",
        },
        {
          id: "fire",
          label: "Amazon Fire TV",
          sub: "A Fire TV stick, cube or a TV with Fire TV built in",
          result: "fire",
          device: "Fire TV",
        },
        { id: "roku", label: "Roku", result: "roku", device: "Roku" },
        { id: "apple", label: "Apple TV", result: "apple", device: "Apple TV" },
        {
          id: "own-system",
          label: "Samsung, LG or Vizio TV using its own apps",
          result: "own-system",
          device: "Samsung, LG or Vizio TV",
        },
        {
          id: "console",
          label: "Xbox, PlayStation or Nintendo Switch",
          result: "console",
          device: "Game console",
        },
        { id: "unsure", label: "I'm not sure", next: "identify", device: "TV" },
      ],
    },

    identify: {
      question: "Turn on the TV and look at the home screen. Which fits best?",
      help: "The home screen is where you land after pressing the Home button on the remote.",
      options: [
        {
          id: "google-tv-home",
          label: "It says Google TV, with tabs like For you, Movies and Shows",
          next: "tv-computer",
          device: "Google TV",
        },
        {
          id: "play-store",
          label: "There's a Google Play Store app in the apps row",
          next: "version",
          device: "Android TV",
        },
        {
          id: "fire-home",
          label: "It says Fire TV, or shows Amazon Prime Video everywhere",
          result: "fire",
          device: "Fire TV",
        },
        {
          id: "roku-home",
          label: "A purple Roku home screen",
          result: "roku",
          device: "Roku",
        },
        {
          id: "other-home",
          label: "Something else, like Samsung, LG or Vizio's own home screen",
          result: "own-system",
        },
        {
          id: "still-unsure",
          label: "I still can't tell",
          result: "tv-unknown",
        },
      ],
    },

    "builtin-kind": {
      question: "Does the home screen say Google TV?",
      help: "Google TV is the newer home screen, with tabs like For you, Movies and Shows across the top. Every Google TV is new enough for TV Limiter.",
      options: [
        {
          id: "yes-google-tv",
          label: "Yes, it says Google TV",
          next: "tv-computer",
          device: "TV with Google TV",
        },
        {
          id: "no-android-tv",
          label: "No, it's the older Android TV home screen",
          next: "version",
          device: "TV with Android TV",
        },
        { id: "dont-know", label: "I don't know", next: "version" },
      ],
    },

    "box-kind": {
      question: "Does the home screen say Google TV?",
      help: "Newer boxes run Google TV. Older ones, and most other boxes, run Android TV.",
      options: [
        {
          id: "yes-google-tv",
          label: "Yes, it says Google TV",
          next: "tv-computer",
          device: "Google TV box",
        },
        {
          id: "no-android-tv",
          label: "No, it's the older Android TV home screen",
          next: "version",
        },
        { id: "dont-know", label: "I don't know", next: "version" },
      ],
    },

    version: {
      question: "Which Android TV version does it have?",
      help: "On the TV, open Settings, then Device Preferences, then About, and look at Android TV OS version. Some TVs put About under System instead.",
      options: [
        {
          id: "v8-plus",
          label: "8.0 or higher (8, 9, 10, 11, 12, 13, 14...)",
          next: "tv-computer",
        },
        { id: "v7-minus", label: "7.1 or lower", result: "too-old" },
        { id: "cant-find", label: "I can't find it", result: "check-version" },
      ],
    },

    "tv-computer": {
      question:
        "Can you use a Windows, Mac or Linux computer for about 15 minutes?",
      help: "TV Limiter isn't on Google Play yet. Until it is, you install it once from a computer on the same Wi-Fi as the TV. After that you never need the computer again.",
      options: [
        { id: "yes", label: "Yes", result: "tv-works" },
        {
          id: "no",
          label: "No, just the TV and my phone",
          result: "tv-works-wait",
        },
      ],
    },

    // ---- Computers ----

    computer: {
      question: "What kind of computer does your child use?",
      options: [
        {
          id: "windows",
          label: "Windows PC",
          next: "browser-windows",
          device: "Windows PC",
        },
        { id: "mac", label: "Mac", next: "browser-mac", device: "Mac" },
        {
          id: "chromebook",
          label: "Chromebook",
          result: "chromebook",
          device: "Chromebook",
        },
        {
          id: "linux",
          label: "Linux",
          result: "linux",
          device: "Linux computer",
        },
      ],
    },

    "browser-windows": {
      question: "Which web browser does your child use?",
      help: "If there's more than one, check each. Children can switch browsers, so the locked setup turns off the ones you don't cover.",
      options: [
        {
          id: "chrome",
          label: "Google Chrome",
          result: "browser-ok",
          browser: "Chrome",
        },
        {
          id: "edge",
          label: "Microsoft Edge",
          result: "browser-ok",
          browser: "Edge",
        },
        { id: "brave", label: "Brave", result: "browser-ok", browser: "Brave" },
        {
          id: "firefox",
          label: "Firefox",
          result: "browser-firefox",
          browser: "Firefox",
        },
        {
          id: "other",
          label: "Something else, like Opera or Vivaldi",
          result: "browser-other",
        },
      ],
    },

    "browser-mac": {
      question: "Which web browser does your child use?",
      help: "If there's more than one, check each. Children can switch browsers, so the locked setup turns off the ones you don't cover.",
      options: [
        { id: "safari", label: "Safari", result: "safari", browser: "Safari" },
        {
          id: "chrome",
          label: "Google Chrome",
          result: "browser-ok",
          browser: "Chrome",
        },
        {
          id: "edge",
          label: "Microsoft Edge",
          result: "browser-ok",
          browser: "Edge",
        },
        { id: "brave", label: "Brave", result: "browser-ok", browser: "Brave" },
        {
          id: "firefox",
          label: "Firefox",
          result: "browser-firefox",
          browser: "Firefox",
        },
        {
          id: "other",
          label: "Something else, like Opera, Vivaldi or Arc",
          result: "browser-other",
        },
      ],
    },

    // ---- Parent phones ----

    "parent-phone": {
      question: "What phone do you have?",
      options: [
        {
          id: "android",
          label: "Android phone or tablet",
          result: "parent-android",
          device: "Your Android phone",
        },
        {
          id: "iphone",
          label: "iPhone",
          result: "parent-iphone",
          device: "Your iPhone",
        },
        {
          id: "other",
          label: "Something else",
          result: "parent-other",
          device: "Your phone",
        },
      ],
    },
  };

  var START_OVER = { label: "Start over", restart: true };

  var RESULTS = {
    // ---- TVs ----
    "tv-works": {
      tone: "yes",
      title: "Your TV works with TV Limiter",
      body: [
        "It runs Android TV or Google TV on a version TV Limiter supports.",
        "To install it, download the app from GitHub and send it to the TV from your computer. The setup steps walk you through it, including the two permissions TV Limiter needs.",
      ],
      actions: [
        { label: "See the setup steps", href: "#install", primary: true },
        {
          label: "Download from GitHub",
          href: "https://github.com/brynkng/tv-limiter/releases/latest",
        },
      ],
    },
    "tv-works-wait": {
      tone: "yes",
      status: "Google Play coming soon",
      title: "Your TV works with TV Limiter",
      body: [
        "It runs Android TV or Google TV on a version TV Limiter supports.",
        "Right now the only way to install it is from a computer. Once TV Limiter is on Google Play, you'll be able to install it straight from the TV with the remote.",
      ],
      actions: [
        {
          label: "Watch for releases on GitHub",
          href: "https://github.com/brynkng/tv-limiter",
          primary: true,
        },
      ],
    },
    "too-old": {
      tone: "no",
      title: "This TV is too old for TV Limiter",
      body: [
        "TV Limiter needs Android TV 8.0 or newer, and it won't install on anything older.",
        "Check Settings for a system update first, since some older TVs got one. Otherwise, a Google TV Streamer or an onn box plugged into this TV works and costs less than a new TV.",
      ],
      actions: [START_OVER],
    },
    "check-version": {
      tone: "maybe",
      title: "It will probably work, but check the version first",
      body: [
        "TVs made in 2018 or later almost always have Android TV 8.0 or newer.",
        "To be sure, open Settings on the TV and search for About or Version. Look for Android TV OS version or Android version. If it's 8.0 or higher, you're set.",
      ],
      actions: [
        { label: "I found it, check again", step: "version", primary: true },
        START_OVER,
      ],
    },
    fire: {
      tone: "no",
      title: "Fire TV isn't supported",
      body: [
        "Fire TV runs Amazon's own system, not Android TV or Google TV, and TV Limiter isn't made or tested for it. Newer Fire TV sticks don't run Android at all.",
        "Amazon has its own time limits in the Fire TV's parental controls. If you'd rather use TV Limiter, a Google TV Streamer or an onn box plugged into the same TV works.",
      ],
      actions: [START_OVER],
    },
    roku: {
      tone: "no",
      title: "Roku isn't supported",
      body: [
        "TV Limiter is an Android app, and Roku runs its own system that can't install it.",
        "A Google TV Streamer or an onn box plugged into the same TV works with TV Limiter.",
      ],
      actions: [START_OVER],
    },
    apple: {
      tone: "no",
      title: "Apple TV isn't supported",
      body: [
        "TV Limiter is an Android app, so it can't run on Apple TV. Apple TV has its own limits under Screen Time in its Settings.",
      ],
      actions: [START_OVER],
    },
    "own-system": {
      tone: "no",
      title: "This TV's own system isn't supported",
      body: [
        "Samsung (Tizen), LG (webOS) and Vizio TVs run their own systems, which can't install Android apps.",
        "You can still use TV Limiter on this TV: plug in a Google TV Streamer or an onn box and watch through that.",
      ],
      actions: [START_OVER],
    },
    console: {
      tone: "no",
      title: "Game consoles aren't supported",
      body: [
        "TV Limiter only runs on Android TV and Google TV. Xbox, PlayStation and Nintendo each have their own family settings with daily time limits.",
      ],
      actions: [START_OVER],
    },
    "tv-unknown": {
      tone: "maybe",
      title: "We can't tell yet",
      body: [
        'Look up your TV\'s model number (it\'s on a sticker on the back, or in Settings under About) and search for it with the words "Android TV" or "Google TV".',
        "If it runs Android TV 8.0 or newer, or Google TV, it works with TV Limiter.",
      ],
      actions: [START_OVER],
    },

    // ---- Computers ----
    "browser-ok": {
      tone: "yes",
      status: SOON,
      title: "{browser} will work with the TubeGuard browser extension",
      body: [
        "The extension gives each child daily time limits on websites and for the whole browser, with a profile for each child and a parent passkey, like TV Limiter. For a TubeGuard family, it also checks YouTube videos.",
        "An optional locked setup stops a child from removing the extension or using a private window.",
      ],
      actions: [START_OVER],
    },
    "browser-firefox": {
      tone: "yes",
      status: SOON,
      title: "Firefox will work with the TubeGuard browser extension",
      body: [
        "It needs Firefox 128 or newer. To check, open the Firefox menu, then Help, then About Firefox. It updates itself, so most computers already have a new enough version.",
        "The extension gives each child daily time limits on websites and for the whole browser, with a profile for each child and a parent passkey, like TV Limiter.",
      ],
      actions: [START_OVER],
    },
    "browser-other": {
      tone: "maybe",
      title: "This browser isn't supported",
      body: [
        "The extension is made for Chrome, Edge, Brave and Firefox. Browsers like Opera and Vivaldi are built like Chrome, so it may install, but it isn't tested there.",
        "For a child's computer, we suggest using one of the four supported browsers and letting the locked setup turn off the others.",
      ],
      actions: [START_OVER],
    },
    safari: {
      tone: "yes",
      status: LATER,
      title: "Safari support is planned",
      body: [
        "The extension will come to Safari after Chrome, Edge, Brave and Firefox, since Safari extensions are packaged as Mac apps.",
        "Until then, a child on a Mac can use Chrome, Edge, Brave or Firefox with the extension.",
      ],
      actions: [START_OVER],
    },
    chromebook: {
      tone: "yes",
      status: LATER,
      title: "Chromebook support is planned",
      body: [
        "Chromebooks are locked down through Google Family Link or a school, not the settings the extension uses on Windows and Mac, so they come later.",
        "For now, Google Family Link has its own time limits for Chromebooks.",
      ],
      actions: [START_OVER],
    },
    linux: {
      tone: "maybe",
      title: "Linux isn't supported",
      body: [
        "The extension is made for Windows and Mac. It may install in Chrome, Brave or Firefox on Linux, but the locked setup, which stops a child from removing it, is only for Windows and Mac.",
      ],
      actions: [START_OVER],
    },

    // ---- Phones ----
    "parent-android": {
      tone: "yes",
      status: SOON,
      title: "The TubeGuard parent app is coming to Android",
      body: [
        "Get alerts about what your child watched, and approve or deny their requests right from the notification. It will be on Google Play for Android phones and tablets.",
        "Until then, the TubeGuard website works in your phone's browser.",
      ],
      actions: [START_OVER],
    },
    "parent-iphone": {
      tone: "yes",
      status: LATER,
      title: "The TubeGuard parent app is coming to iPhone",
      body: [
        "It comes to the App Store after the Android version, with the same alerts and the same Approve and Deny buttons in notifications.",
        "Until then, the TubeGuard website works in Safari on your iPhone. Add it to your home screen to get notifications.",
      ],
      actions: [START_OVER],
    },
    "parent-other": {
      tone: "maybe",
      title: "Use the TubeGuard website",
      body: [
        "The parent app is for Android and iPhone. On any other phone, the TubeGuard website works in the phone's web browser.",
      ],
      actions: [START_OVER],
    },
    "kid-phone": {
      tone: "yes",
      status: LATER,
      title: "Limits in the web browser on phones are planned",
      body: [
        "Website time limits in a phone or tablet's browser are planned for later. Apps on the phone, like the YouTube app, won't be covered.",
        "For those, Google Family Link (Android) and Screen Time (iPhone and iPad) have their own daily limits.",
      ],
      actions: [START_OVER],
    },
  };

  // Pure lookup: what comes after picking an option on a step.
  function choose(stepId, optionId) {
    var step = STEPS[stepId];
    if (!step) return null;
    for (var i = 0; i < step.options.length; i++) {
      var opt = step.options[i];
      if (opt.id === optionId) {
        return opt.next
          ? { step: opt.next, option: opt }
          : { result: opt.result, option: opt };
      }
    }
    return null;
  }

  // What to call the device in the summary, from the answers given so far.
  function describe(path, resultId) {
    var device = null,
      browser = null,
      tested = false;
    path.forEach(function (opt) {
      if (opt.device) device = opt.device;
      if (opt.browser) browser = opt.browser;
      if (opt.tested) tested = true;
    });
    var label = browser
      ? browser + (device ? " on " + device : "")
      : device || "Device";
    var isTv = resultId === "tv-works" || resultId === "tv-works-wait";
    return {
      label: label,
      browser: browser,
      tested: isTv && tested,
      untestedTv: isTv && !tested,
    };
  }

  var api = {
    STEPS: STEPS,
    RESULTS: RESULTS,
    choose: choose,
    describe: describe,
  };

  if (typeof module !== "undefined" && module.exports) {
    module.exports = api;
    return;
  }
  root.DeviceCheck = api;

  // ---- Page UI ----

  function el(tag, attrs, children) {
    var node = document.createElement(tag);
    for (var k in attrs || {}) {
      if (k === "text") node.textContent = attrs[k];
      else if (k === "onclick") node.addEventListener("click", attrs[k]);
      else node.setAttribute(k, attrs[k]);
    }
    (children || []).forEach(function (c) {
      if (c) node.appendChild(c);
    });
    return node;
  }

  var ICON = { yes: "✓", maybe: "?", no: "✕" };

  function mount(container, summary) {
    var history = []; // earlier screens, for Back
    var current = { step: "start", path: [] };
    var saved = []; // devices already checked

    function go(next, remember) {
      if (remember) history.push(current);
      current = next;
      render(true);
    }

    function pick(stepId, opt) {
      var r = choose(stepId, opt.id);
      var path = current.path.concat([opt]);
      go(
        r.step
          ? { step: r.step, path: path }
          : { result: r.result, path: path },
        true,
      );
    }

    function back() {
      if (history.length) {
        current = history.pop();
        render(true);
      }
    }

    function restart() {
      history = [];
      current = { step: "start", path: [] };
      render(true);
    }

    function saveAndRestart() {
      saved.push(summaryItem(current));
      renderSummary();
      restart();
    }

    function summaryItem(state) {
      var result = RESULTS[state.result];
      var info = describe(state.path, state.result);
      var words = { yes: "Works", maybe: "Maybe", no: "Doesn't work" }[
        result.tone
      ];
      if (info.tested) words = "Works, tested";
      else if (info.untestedTv) words = "Should work";
      else if (result.status === LATER) words = "Planned";
      var parts = [words];
      if (result.status && result.status !== LATER) parts.push(result.status);
      return {
        label: info.label,
        tone: result.tone,
        text: parts.join(". "),
      };
    }

    function render(moveFocus) {
      container.innerHTML = "";
      container.appendChild(
        el("div", { class: "dc-head" }, [
          el("span", {
            class: "dc-progress",
            text: current.result
              ? "Your answer"
              : "Question " + (history.length + 1),
          }),
          history.length
            ? el("button", {
                type: "button",
                class: "dc-back",
                onclick: back,
                text: "Back",
              })
            : null,
        ]),
      );
      container.appendChild(
        current.result ? renderResult() : renderStep(current.step),
      );
      if (moveFocus) {
        var heading = container.querySelector("[data-dc-focus]");
        if (heading) heading.focus({ preventScroll: true });
      }
    }

    function renderStep(stepId) {
      var step = STEPS[stepId];
      var list = el("div", { class: "dc-options", role: "list" });
      step.options.forEach(function (opt) {
        list.appendChild(
          el("div", { role: "listitem" }, [
            el(
              "button",
              {
                type: "button",
                class: "dc-option",
                "data-option": opt.id,
                onclick: function () {
                  pick(stepId, opt);
                },
              },
              [
                el("span", { class: "dc-option-label", text: opt.label }),
                opt.sub
                  ? el("span", { class: "dc-option-sub", text: opt.sub })
                  : null,
              ],
            ),
          ]),
        );
      });
      return el("div", { class: "dc-step" }, [
        el("h3", {
          class: "dc-question",
          tabindex: "-1",
          "data-dc-focus": "",
          text: step.question,
        }),
        step.help ? el("p", { class: "dc-help", text: step.help }) : null,
        list,
      ]);
    }

    function renderResult() {
      var result = RESULTS[current.result];
      var info = describe(current.path, current.result);
      var tags = [];
      if (result.status)
        tags.push(el("span", { class: "dc-tag", text: result.status }));
      if (info.tested)
        tags.push(
          el("span", {
            class: "dc-tag dc-tag-tested",
            text: "Tested on this device",
          }),
        );

      var body = result.body.map(function (p) {
        return el("p", { text: p.replace("{browser}", info.browser || "") });
      });
      if (info.untestedTv) {
        body.push(
          el("p", {
            class: "dc-note",
            text: "This should work, but we haven't tested TV Limiter on this exact device yet. If something doesn't block, tell us on GitHub and we'll look into it.",
          }),
        );
      }

      var actions = el("div", { class: "dc-actions" });
      result.actions.forEach(function (a) {
        var cls = "button" + (a.primary ? " button-primary" : "");
        if (a.href) {
          var link = el("a", { class: cls, href: a.href, text: a.label });
          if (a.href.indexOf("http") === 0)
            link.setAttribute("rel", "noopener");
          actions.appendChild(link);
        } else if (!a.restart) {
          actions.appendChild(
            el("button", {
              type: "button",
              class: cls,
              text: a.label,
              onclick: function () {
                go({ step: a.step, path: current.path }, true);
              },
            }),
          );
        }
      });
      var hasPrimary = result.actions.some(function (a) {
        return a.primary;
      });
      actions.appendChild(
        el("button", {
          type: "button",
          class: "button" + (hasPrimary ? "" : " button-primary"),
          onclick: saveAndRestart,
          text: "Check another device",
        }),
      );

      return el("div", { class: "dc-result dc-" + result.tone }, [
        el("div", {
          class: "dc-badge",
          "aria-hidden": "true",
          text: ICON[result.tone],
        }),
        tags.length ? el("div", { class: "dc-tags" }, tags) : null,
        el("h3", {
          class: "dc-result-title",
          tabindex: "-1",
          "data-dc-focus": "",
          text: result.title.replace("{browser}", info.browser || ""),
        }),
        el("div", { class: "dc-result-body" }, body),
        actions,
      ]);
    }

    function renderSummary() {
      if (!summary) return;
      summary.innerHTML = "";
      summary.hidden = saved.length === 0;
      if (!saved.length) return;
      var list = el("ul", { class: "dc-summary-list" });
      saved.forEach(function (item) {
        list.appendChild(
          el("li", { class: "dc-summary-item dc-" + item.tone }, [
            el("span", {
              class: "dc-summary-dot",
              "aria-hidden": "true",
              text: ICON[item.tone],
            }),
            el("span", { class: "dc-summary-label", text: item.label }),
            el("span", { class: "dc-summary-text", text: item.text }),
          ]),
        );
      });
      summary.appendChild(el("h3", { text: "Devices you've checked" }));
      summary.appendChild(list);
    }

    render(false);
    renderSummary();
  }

  document.addEventListener("DOMContentLoaded", function () {
    var container = document.getElementById("device-check");
    if (container) mount(container, document.getElementById("device-summary"));
  });
})(this);
