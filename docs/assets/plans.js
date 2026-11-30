// The "TV Limiter only" and "TubeGuard Premium and Plus" tabs, and the
// 1 TV or up to 3 TVs price switch. Prices are the proposed plans in TubeGuard's
// docs/plans/2026-11-27-feat-cost-savings-plan.md (Family and Household).
(function () {
  "use strict";

  document.addEventListener("DOMContentLoaded", function () {
    var tabs = Array.prototype.slice.call(document.querySelectorAll('.plan-toggle [role="tab"]'));
    if (!tabs.length) return;

    function select(tab, focus) {
      tabs.forEach(function (t) {
        var on = t === tab;
        t.setAttribute("aria-selected", on ? "true" : "false");
        t.tabIndex = on ? 0 : -1;
        document.getElementById(t.getAttribute("aria-controls")).hidden = !on;
      });
      if (focus) tab.focus();
    }

    function byName(name) {
      return document.getElementById(name === "tubeguard" ? "tab-tubeguard" : "tab-free");
    }

    tabs.forEach(function (tab, i) {
      tab.addEventListener("click", function () { select(tab, false); });
      tab.addEventListener("keydown", function (e) {
        var next = null;
        if (e.key === "ArrowRight" || e.key === "ArrowDown") next = tabs[(i + 1) % tabs.length];
        else if (e.key === "ArrowLeft" || e.key === "ArrowUp") next = tabs[(i - 1 + tabs.length) % tabs.length];
        else if (e.key === "Home") next = tabs[0];
        else if (e.key === "End") next = tabs[tabs.length - 1];
        if (next) {
          e.preventDefault();
          select(next, true);
        }
      });
    });

    // Links elsewhere on the page that point into the TubeGuard tab open it first.
    document.addEventListener("click", function (e) {
      var link = e.target.closest && e.target.closest("a[data-open-tab]");
      if (link) select(byName(link.getAttribute("data-open-tab")), false);
    });
    if (location.hash === "#account-data" || location.hash === "#tubeguard") {
      select(byName("tubeguard"), false);
    }

    // 1 TV or up to 3 TVs.
    var priced = document.querySelectorAll("#panel-tubeguard [data-family]");
    document.querySelectorAll('input[name="plan-size"]').forEach(function (input) {
      input.addEventListener("change", function () {
        var size = input.value;
        priced.forEach(function (el) { el.textContent = el.getAttribute("data-" + size); });
      });
    });
  });
})();
