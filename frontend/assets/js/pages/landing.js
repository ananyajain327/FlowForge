/**
 * FlowForge Landing Page Interactive Workflow Demo (Phase 1)
 */
document.addEventListener("DOMContentLoaded", () => {
  const STEP_DETAILS = {
    start: {
      badge: "START NODE",
      title: "1. Request Submitted",
      role: "Requester",
      sla: "Instant",
      rule: "Validates dynamic form fields and assigns unique code (e.g. REQ-2026-0142)."
    },
    dept: {
      badge: "APPROVAL NODE",
      title: "2. Department Head Review",
      role: "Manager / Dept Head",
      sla: "24h Target • Reminder at 18h",
      rule: "Routes automatically to the requester's department manager."
    },
    condition: {
      badge: "CONDITION NODE",
      title: "3. Budget Threshold Check",
      role: "Workflow Engine",
      sla: "Automated",
      rule: "If amount > ₹10,000, route to Finance Approval; otherwise skip directly to Notification."
    },
    finance: {
      badge: "APPROVAL NODE",
      title: "4. Finance Committee Sign-off",
      role: "Approver (Finance)",
      sla: "48h Target • Escalates to Admin",
      rule: "Supports Approve, Reject, or Request Changes with mandatory audit comment."
    },
    end: {
      badge: "NOTIFICATION & END",
      title: "5. Notify & Complete",
      role: "System",
      sla: "Instant",
      rule: "Sends email + in-app confirmation, locks audit trail, and closes workflow instance."
    }
  };

  const nodes = document.querySelectorAll(".ff-wf-node[data-step]");
  const badgeEl = document.getElementById("ff-demo-badge");
  const titleEl = document.getElementById("ff-demo-title");
  const roleEl = document.getElementById("ff-demo-role");
  const slaEl = document.getElementById("ff-demo-sla");
  const ruleEl = document.getElementById("ff-demo-rule");

  function selectStep(stepKey) {
    const info = STEP_DETAILS[stepKey];
    if (!info) return;

    nodes.forEach((n) => n.classList.toggle("active", n.dataset.step === stepKey));
    if (badgeEl) badgeEl.textContent = info.badge;
    if (titleEl) titleEl.textContent = info.title;
    if (roleEl) roleEl.textContent = info.role;
    if (slaEl) slaEl.textContent = info.sla;
    if (ruleEl) ruleEl.textContent = info.rule;
  }

  nodes.forEach((node) => {
    node.addEventListener("click", () => selectStep(node.dataset.step));
    node.addEventListener("keydown", (e) => {
      if (e.key === "Enter" || e.key === " ") {
        e.preventDefault();
        selectStep(node.dataset.step);
      }
    });
  });

  selectStep("dept");
});
