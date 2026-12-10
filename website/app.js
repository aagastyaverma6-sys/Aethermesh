(() => {
  "use strict";

  const RADAR_RADIUS_M = 5000;
  const HYPRANGE_MULTIPLIER = 1.45;
  const PRIMARY_AES_KEY = "AETHER-TAC-K128!";
  const ROGUE_AES_KEY = "ROGUE-INTRUDER99";

  // =========================================================================
  // 1. NETWORK TOPOLOGY & REROUTING SANDBOX
  // =========================================================================
  const INITIAL_NODES = [
    { id: "YOU", label: "You", x: 0, y: 0, fixed: true, online: true },
    { id: "TAB-01", label: "Tablet", x: 1150, y: -900, fixed: false, online: true },
    { id: "RELAY-A", label: "Relay A", x: 1550, y: 780, fixed: false, online: true },
    { id: "RELAY-B", label: "Relay B", x: -1350, y: 1200, fixed: false, online: true },
    { id: "GATEWAY", label: "Peer D", x: 2450, y: 2150, fixed: false, online: true },
  ];

  const radarState = {
    nodes: structuredClone(INITIAL_NODES),
    baseRangeM: 2200,
    hypRangeEnabled: false,
    draggingId: null,
    lastRouteKey: "",
    pulse: null,
  };

  const radarCanvas = document.getElementById("radarCanvas");
  const radarCtx = radarCanvas ? radarCanvas.getContext("2d") : null;
  const rangeSlider = document.getElementById("rangeSlider");
  const rangeLabel = document.getElementById("rangeLabel");
  const radarHorizonTag = document.getElementById("radarHorizonTag");
  const radarRouteBadge = document.getElementById("radarRouteBadge");
  const radarEfficiencyBadge = document.getElementById("radarEfficiencyBadge");
  const routeStatusChip = document.getElementById("routeStatusChip");
  const metricEff = document.getElementById("metricEff");
  const metricPathDesc = document.getElementById("metricPathDesc");
  const metricPeers = document.getElementById("metricPeers");
  const metricLatency = document.getElementById("metricLatency");
  const nodeToggleList = document.getElementById("nodeToggleList");
  const sandboxLog = document.getElementById("sandboxLog");
  const toggleHypRangeBtn = document.getElementById("toggleHypRangeBtn");
  const hypRangeState = document.getElementById("hypRangeState");
  const toggleBlackoutBtn = document.getElementById("toggleBlackoutBtn");
  const broadcastSosBtn = document.getElementById("broadcastSosBtn");
  const resetRadarBtn = document.getElementById("resetRadarBtn");

  function nowTime() {
    return new Date().toTimeString().slice(0, 8);
  }

  function appendSandboxLog(tag, tagClass, message) {
    if (!sandboxLog) return;
    const row = document.createElement("div");
    row.className = "log-line";
    const ts = document.createElement("span");
    ts.className = "t-ts";
    ts.textContent = nowTime() + " ";
    const badge = document.createElement("span");
    badge.className = tagClass;
    badge.textContent = `${tag} `;
    const body = document.createElement("span");
    body.textContent = message;
    row.append(ts, badge, body);
    sandboxLog.prepend(row);
    while (sandboxLog.children.length > 24) {
      sandboxLog.removeChild(sandboxLog.lastChild);
    }
  }

  function effectiveRangeM() {
    const raw = radarState.hypRangeEnabled
      ? Math.round(radarState.baseRangeM * HYPRANGE_MULTIPLIER)
      : radarState.baseRangeM;
    return Math.min(RADAR_RADIUS_M, raw);
  }

  function distanceMeters(a, b) {
    return Math.hypot(a.x - b.x, a.y - b.y);
  }

  function edgeLatencyMs(distM) {
    return Math.max(4, Math.round(4 + (distM / 1000) * 8));
  }

  function computeMeshTopology() {
    const horizon = effectiveRangeM();
    const onlineNodes = radarState.nodes.filter((n) => n.online);
    const edges = [];

    for (let i = 0; i < onlineNodes.length; i++) {
      for (let j = i + 1; j < onlineNodes.length; j++) {
        const a = onlineNodes[i];
        const b = onlineNodes[j];
        const d = distanceMeters(a, b);
        if (d <= horizon) {
          edges.push({ a: a.id, b: b.id, distM: d, latencyMs: edgeLatencyMs(d) });
        }
      }
    }

    const distMap = new Map();
    const prevMap = new Map();
    const unvisited = new Set(onlineNodes.map((n) => n.id));
    onlineNodes.forEach((n) => distMap.set(n.id, n.id === "YOU" ? 0 : Infinity));

    while (unvisited.size > 0) {
      let currentId = null;
      let bestDist = Infinity;
      for (const id of unvisited) {
        const val = distMap.get(id);
        if (val < bestDist) {
          bestDist = val;
          currentId = id;
        }
      }
      if (!currentId || bestDist === Infinity) break;
      unvisited.delete(currentId);

      for (const edge of edges) {
        const neighbor = edge.a === currentId ? edge.b : edge.b === currentId ? edge.a : null;
        if (!neighbor || !unvisited.has(neighbor)) continue;
        const alt = bestDist + edge.latencyMs;
        if (alt < distMap.get(neighbor)) {
          distMap.set(neighbor, alt);
          prevMap.set(neighbor, currentId);
        }
      }
    }

    const gateway = radarState.nodes.find((n) => n.id === "GATEWAY");
    let targetId = "GATEWAY";
    if (!gateway || !gateway.online || distMap.get("GATEWAY") === Infinity) {
      let fallbackBest = -1;
      targetId = null;
      for (const n of onlineNodes) {
        if (n.id === "YOU") continue;
        const l = distMap.get(n.id);
        if (l !== undefined && l < Infinity && l >= fallbackBest) {
          fallbackBest = l;
          targetId = n.id;
        }
      }
    }

    const path = [];
    if (targetId && distMap.get(targetId) < Infinity) {
      let cur = targetId;
      while (cur) {
        path.unshift(cur);
        cur = prevMap.get(cur);
      }
    }

    const totalLatency = path.length >= 2 ? distMap.get(path[path.length - 1]) : 0;
    const hops = Math.max(0, path.length - 1);
    const gatewayReached = path[path.length - 1] === "GATEWAY";
    const efficiency =
      hops > 0
        ? Math.max(18, Math.min(99, Math.round(100 - (hops - 1) * 7 - totalLatency / 7)))
        : 0;

    return {
      horizon,
      edges,
      path,
      hops,
      totalLatency,
      efficiency,
      gatewayReached,
      onlinePeers: Math.max(0, onlineNodes.length - 1),
      totalPeers: radarState.nodes.length - 1,
    };
  }

  function updateRadarUI(announceReroute = true) {
    const topo = computeMeshTopology();
    if (rangeLabel) rangeLabel.textContent = `Range: ${radarState.baseRangeM}m`;
    if (radarHorizonTag) {
      radarHorizonTag.textContent = `Range: ${topo.horizon}m${radarState.hypRangeEnabled ? " (1.45x)" : ""}`;
    }
    if (hypRangeState) hypRangeState.textContent = radarState.hypRangeEnabled ? "ON" : "OFF";

    const routeStr = topo.path.length >= 2 ? topo.path.join(" -> ") : "No path";
    const isRerouted = topo.gatewayReached && topo.path.includes("RELAY-B");

    if (metricEff) metricEff.textContent = topo.hops > 0 ? `${topo.efficiency}%` : "0%";
    if (radarEfficiencyBadge) {
      radarEfficiencyBadge.textContent = `${topo.efficiency}% efficiency`;
      radarEfficiencyBadge.className = `status-pill ${
        topo.efficiency >= 80 ? "status-green" : topo.hops > 0 ? "status-amber" : "status-red"
      }`;
    }
    if (metricPathDesc) metricPathDesc.textContent = routeStr;
    if (metricPeers) metricPeers.textContent = `${topo.onlinePeers} / ${topo.totalPeers}`;
    if (metricLatency) {
      metricLatency.textContent = topo.hops > 0 ? `${topo.totalLatency} ms latency` : "No alternate path";
    }
    if (radarRouteBadge) {
      radarRouteBadge.textContent = topo.hops > 0 ? `${topo.hops} hop(s)${isRerouted ? " (rerouted)" : ""}` : "Disconnected";
      radarRouteBadge.style.color = isRerouted ? "#b45309" : topo.hops > 0 ? "#1f5e5b" : "#b91c1c";
    }

    if (routeStatusChip) {
      if (!topo.gatewayReached && topo.hops === 0) {
        routeStatusChip.textContent = "Disconnected";
        routeStatusChip.className = "status-pill status-red";
      } else if (!topo.gatewayReached) {
        routeStatusChip.textContent = "Partial";
        routeStatusChip.className = "status-pill status-amber";
      } else if (isRerouted) {
        routeStatusChip.textContent = "Rerouted";
        routeStatusChip.className = "status-pill status-amber";
      } else {
        routeStatusChip.textContent = "Connected";
        routeStatusChip.className = "status-pill status-green";
      }
    }

    const relayA = radarState.nodes.find((n) => n.id === "RELAY-A");
    if (toggleBlackoutBtn && relayA) {
      toggleBlackoutBtn.textContent = relayA.online ? "Test relay outage" : "Restore Relay A";
    }

    if (announceReroute && radarState.lastRouteKey && radarState.lastRouteKey !== routeStr) {
      if (topo.gatewayReached && isRerouted) {
        appendSandboxLog("REROUTE", "log-tag-warn", `Rerouted via ${routeStr} (${topo.totalLatency} ms)`);
      } else if (topo.gatewayReached) {
        appendSandboxLog("ROUTE", "log-tag-ok", `Path updated: ${routeStr} (${topo.totalLatency} ms)`);
      } else {
        appendSandboxLog("LINK", "log-tag-crit", `Peer D unreachable at ${topo.horizon}m range.`);
      }
    }
    radarState.lastRouteKey = routeStr;
    renderNodePills();
    drawRadarCanvas(topo);
  }

  function renderNodePills() {
    if (!nodeToggleList) return;
    nodeToggleList.innerHTML = "";
    radarState.nodes
      .filter((n) => !n.fixed)
      .forEach((node) => {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = `node-pill${node.online ? "" : " offline"}`;
        btn.textContent = `${node.id} · ${node.online ? "On" : "Muted"}`;
        btn.addEventListener("click", () => {
          node.online = !node.online;
          appendSandboxLog(
            "NODE",
            node.online ? "log-tag-ok" : "log-tag-crit",
            `${node.id} ${node.online ? "restored" : "muted"}`
          );
          updateRadarUI(true);
        });
        nodeToggleList.appendChild(btn);
      });
  }

  function drawRadarCanvas(topoInput) {
    if (!radarCanvas || !radarCtx) return;
    const topo = topoInput || computeMeshTopology();
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const rect = radarCanvas.getBoundingClientRect();
    const size = Math.max(260, Math.round(rect.width || 560));

    if (radarCanvas.width !== size * dpr || radarCanvas.height !== size * dpr) {
      radarCanvas.width = size * dpr;
      radarCanvas.height = size * dpr;
    }

    const ctx = radarCtx;
    ctx.save();
    ctx.scale(dpr, dpr);
    ctx.clearRect(0, 0, size, size);

    const cx = size / 2;
    const cy = size / 2;
    const scale = (size * 0.43) / RADAR_RADIUS_M;
    const toPx = (node) => ({ x: cx + node.x * scale, y: cy + node.y * scale });

    ctx.lineWidth = 1;
    ctx.font = '500 10px "JetBrains Mono", monospace';
    ctx.textAlign = "center";

    [0.25, 0.5, 0.75, 1].forEach((ratio) => {
      const rPx = RADAR_RADIUS_M * ratio * scale;
      ctx.beginPath();
      ctx.arc(cx, cy, rPx, 0, Math.PI * 2);
      ctx.strokeStyle = "rgba(24, 24, 27, 0.10)";
      ctx.stroke();
      ctx.fillStyle = "#71717a";
      ctx.fillText(`${((RADAR_RADIUS_M * ratio) / 1000).toFixed(ratio === 1 ? 0 : 1)}km`, cx, cy - rPx + 12);
    });

    const horizonPx = topo.horizon * scale;
    ctx.beginPath();
    ctx.arc(cx, cy, horizonPx, 0, Math.PI * 2);
    ctx.setLineDash([6, 5]);
    ctx.lineWidth = 1.4;
    ctx.strokeStyle = "rgba(31, 94, 91, 0.42)";
    ctx.stroke();
    ctx.setLineDash([]);

    const pathPairs = new Set();
    for (let i = 0; i < topo.path.length - 1; i++) {
      pathPairs.add(`${topo.path[i]}->${topo.path[i + 1]}`);
      pathPairs.add(`${topo.path[i + 1]}->${topo.path[i]}`);
    }
    const isRerouted = topo.gatewayReached && topo.path.includes("RELAY-B");

    topo.edges.forEach((edge) => {
      const na = radarState.nodes.find((n) => n.id === edge.a);
      const nb = radarState.nodes.find((n) => n.id === edge.b);
      if (!na || !nb) return;
      const pa = toPx(na);
      const pb = toPx(nb);
      const onPath = pathPairs.has(`${edge.a}->${edge.b}`);
      ctx.beginPath();
      ctx.moveTo(pa.x, pa.y);
      ctx.lineTo(pb.x, pb.y);
      ctx.lineWidth = onPath ? 2.4 : 1;
      ctx.strokeStyle = onPath ? (isRerouted ? "#b45309" : "#1f5e5b") : "rgba(31, 94, 91, 0.25)";
      ctx.stroke();
    });

    if (radarState.pulse && radarState.pulse.pathIds.length >= 2) {
      const ids = radarState.pulse.pathIds;
      const segments = ids.length - 1;
      const scaled = Math.min(segments - 0.0001, radarState.pulse.progress * segments);
      const segIdx = Math.floor(scaled);
      const t = scaled - segIdx;
      const n1 = radarState.nodes.find((n) => n.id === ids[segIdx]);
      const n2 = radarState.nodes.find((n) => n.id === ids[segIdx + 1]);
      if (n1 && n2) {
        const p1 = toPx(n1);
        const p2 = toPx(n2);
        const px = p1.x + (p2.x - p1.x) * t;
        const py = p1.y + (p2.y - p1.y) * t;
        ctx.beginPath();
        ctx.arc(px, py, 5, 0, Math.PI * 2);
        ctx.fillStyle = "#b91c1c";
        ctx.fill();
      }
    }

    radarState.nodes.forEach((node) => {
      const p = toPx(node);
      const inPath = topo.path.includes(node.id);
      const isHost = node.id === "YOU";
      let fill = "#18181b";
      if (!node.online) fill = "#b91c1c";
      else if (isHost) fill = "#1f5e5b";
      else if (inPath && isRerouted) fill = "#b45309";
      else if (inPath) fill = "#1e6f4c";

      ctx.beginPath();
      ctx.arc(p.x, p.y, isHost ? 7 : 5.5, 0, Math.PI * 2);
      ctx.fillStyle = fill;
      ctx.fill();
      ctx.lineWidth = 2;
      ctx.strokeStyle = "#ffffff";
      ctx.stroke();

      ctx.font = '600 10.5px "JetBrains Mono", monospace';
      ctx.fillStyle = node.online ? "#18181b" : "#b91c1c";
      ctx.fillText(node.online ? node.id : `${node.id} (off)`, p.x, p.y + 18);
    });
    ctx.restore();
  }

  function pointerToMeters(clientX, clientY) {
    const rect = radarCanvas.getBoundingClientRect();
    const cx = rect.width / 2;
    const cy = rect.height / 2;
    const scale = (rect.width * 0.43) / RADAR_RADIUS_M;
    return { x: (clientX - rect.left - cx) / scale, y: (clientY - rect.top - cy) / scale };
  }

  if (radarCanvas) {
    radarCanvas.addEventListener("pointerdown", (e) => {
      const m = pointerToMeters(e.clientX, e.clientY);
      let hit = null;
      let bestDist = 420;
      for (const node of radarState.nodes) {
        if (node.fixed) continue;
        const d = Math.hypot(node.x - m.x, node.y - m.y);
        if (d < bestDist) {
          bestDist = d;
          hit = node;
        }
      }
      if (hit) {
        radarState.draggingId = hit.id;
        radarCanvas.setPointerCapture(e.pointerId);
      }
    });
    radarCanvas.addEventListener("pointermove", (e) => {
      if (!radarState.draggingId) return;
      const node = radarState.nodes.find((n) => n.id === radarState.draggingId);
      if (!node) return;
      const m = pointerToMeters(e.clientX, e.clientY);
      const r = Math.hypot(m.x, m.y);
      const maxR = RADAR_RADIUS_M * 0.94;
      node.x = r > maxR ? Math.round((m.x / r) * maxR) : Math.round(m.x);
      node.y = r > maxR ? Math.round((m.y / r) * maxR) : Math.round(m.y);
      updateRadarUI(true);
    });
    const endDrag = () => {
      radarState.draggingId = null;
    };
    radarCanvas.addEventListener("pointerup", endDrag);
    radarCanvas.addEventListener("pointercancel", endDrag);
    window.addEventListener("resize", () => drawRadarCanvas());
  }

  if (rangeSlider) {
    rangeSlider.addEventListener("input", () => {
      radarState.baseRangeM = Number(rangeSlider.value);
      updateRadarUI(true);
    });
  }
  if (toggleHypRangeBtn) {
    toggleHypRangeBtn.addEventListener("click", () => {
      radarState.hypRangeEnabled = !radarState.hypRangeEnabled;
      appendSandboxLog("BLE", "log-tag-info", radarState.hypRangeEnabled ? "Long-range BLE enabled (1.45x)" : "Standard BLE range restored");
      updateRadarUI(true);
    });
  }
  if (toggleBlackoutBtn) {
    toggleBlackoutBtn.addEventListener("click", () => {
      const relayA = radarState.nodes.find((n) => n.id === "RELAY-A");
      if (!relayA) return;
      relayA.online = !relayA.online;
      appendSandboxLog("TEST", relayA.online ? "log-tag-ok" : "log-tag-warn", relayA.online ? "Relay A restored" : "Relay A muted for outage test");
      updateRadarUI(true);
    });
  }
  if (broadcastSosBtn) {
    broadcastSosBtn.addEventListener("click", () => {
      const topo = computeMeshTopology();
      if (topo.path.length < 2) {
        appendSandboxLog("SOS", "log-tag-crit", "No route available at current range.");
        return;
      }
      appendSandboxLog("SOS", "log-tag-ok", `Sent encrypted SOS via ${topo.path.join(" -> ")} (${topo.totalLatency} ms)`);
      radarState.pulse = { pathIds: [...topo.path], progress: 0 };
      const start = performance.now();
      const tick = (now) => {
        const p = Math.min(1, (now - start) / 1000);
        if (!radarState.pulse) return;
        radarState.pulse.progress = p;
        drawRadarCanvas();
        if (p < 1) requestAnimationFrame(tick);
        else {
          radarState.pulse = null;
          drawRadarCanvas();
        }
      };
      requestAnimationFrame(tick);
    });
  }
  if (resetRadarBtn) {
    resetRadarBtn.addEventListener("click", () => {
      radarState.nodes = structuredClone(INITIAL_NODES);
      radarState.baseRangeM = 2200;
      radarState.hypRangeEnabled = false;
      radarState.pulse = null;
      if (rangeSlider) rangeSlider.value = "2200";
      appendSandboxLog("RESET", "log-tag-info", "Sandbox reset");
      updateRadarUI(false);
    });
  }

  // =========================================================================
  // 2. RADIO STACK TABS
  // =========================================================================
  const RADIO_SPECS = {
    lan: {
      badge: "Priority 1",
      cls: "LanMeshTransport.kt",
      title: "LAN & Mobile Hotspot",
      desc: "Connects phones and tablets on the same Wi-Fi network or hotspot without external internet access.",
      bullets: [
        "UDP discovery beacons on port 45872",
        "TCP packet sockets on port 45873",
        "Automatic timeout cleanup when a device leaves",
      ],
      codeTitle: "LanMeshTransport.kt",
      code: `const val DISCOVERY_UDP_PORT = 45872\nconst val MESSAGE_TCP_PORT = 45873\nconst val WIRE_ENVELOPE = "AETHER_AES128_V1"`,
    },
    hyprange: {
      badge: "Priority 2",
      cls: "BleMeshTransport.kt",
      title: "Long-range BLE (Coded PHY)",
      desc: "Switches supported Bluetooth 5+ radios to Coded PHY for extra reach when Wi-Fi is unavailable.",
      bullets: [
        "GATT service UUID: 0000AE74-0000-1000-8000-00805F9B34FB",
        "Encrypted characteristic: 0000AE75-0000-1000-8000-00805F9B34FB",
        "Applies a 1.45x link range factor inside MeshRouter",
      ],
      codeTitle: "BleMeshTransport.kt",
      code: `AdvertisingSetParameters.Builder()\n  .setLegacyMode(false)\n  .setPrimaryPhy(BluetoothDevice.PHY_LE_CODED)\n  .setSecondaryPhy(BluetoothDevice.PHY_LE_CODED)\n  .build()`,
    },
    btclassic: {
      badge: "Priority 3",
      cls: "BtClassicMeshTransport.kt",
      title: "Bluetooth Classic SPP",
      desc: "Fallback RFCOMM stream transport for paired phones and tablets on older Android versions.",
      bullets: [
        "SPP service UUID: 0000AE76-0000-1000-8000-00805F9B34FB",
        "Discovers nearby adapters and checks bonded devices",
        "Streams encrypted UTF-8 JSON packets",
      ],
      codeTitle: "BtClassicMeshTransport.kt",
      code: `val sppUuid = UUID.fromString("0000AE76-0000-1000-8000-00805F9B34FB")\nadapter.listenUsingInsecureRfcommWithServiceRecord("AetherClassic", sppUuid)`,
    },
    wifidirect: {
      badge: "Priority 4",
      cls: "WifiP2pMeshTransport.kt",
      title: "Wi-Fi Direct",
      desc: "Forms a direct peer-to-peer Wi-Fi group between two Android devices without a hotspot or router.",
      bullets: [
        "Uses WifiP2pManager peer discovery and group negotiation",
        "Resolves Group Owner IP automatically for packet delivery",
        "Uses NEARBY_WIFI_DEVICES with neverForLocation on Android 13+",
      ],
      codeTitle: "WifiP2pMeshTransport.kt",
      code: `wifiP2pManager.discoverPeers(channel, actionListener)`,
    },
  };

  const radioTabs = document.querySelectorAll(".radio-tab");
  const radioBadge = document.getElementById("radioBadge");
  const radioClass = document.getElementById("radioClass");
  const radioTitle = document.getElementById("radioTitle");
  const radioDesc = document.getElementById("radioDesc");
  const radioBullets = document.getElementById("radioBullets");
  const radioCodeTitle = document.getElementById("radioCodeTitle");
  const radioCode = document.getElementById("radioCode");

  function selectRadioTab(key) {
    const spec = RADIO_SPECS[key] || RADIO_SPECS.lan;
    radioTabs.forEach((btn) => {
      const active = btn.dataset.radio === key;
      btn.classList.toggle("active", active);
      btn.setAttribute("aria-selected", active ? "true" : "false");
    });
    if (radioBadge) radioBadge.textContent = spec.badge;
    if (radioClass) radioClass.textContent = spec.cls;
    if (radioTitle) radioTitle.textContent = spec.title;
    if (radioDesc) radioDesc.textContent = spec.desc;
    if (radioCodeTitle) radioCodeTitle.textContent = spec.codeTitle;
    if (radioCode) radioCode.textContent = spec.code;
    if (radioBullets) {
      radioBullets.innerHTML = "";
      spec.bullets.forEach((item) => {
        const li = document.createElement("li");
        li.textContent = item;
        radioBullets.appendChild(li);
      });
    }
  }
  radioTabs.forEach((tab) => tab.addEventListener("click", () => selectRadioTab(tab.dataset.radio)));

  // =========================================================================
  // 3. WEBCRYPTO AES-128 INSPECTOR
  // =========================================================================
  const cryptoInput = document.getElementById("cryptoInput");
  const encryptBtn = document.getElementById("encryptBtn");
  const toggleTamperBtn = document.getElementById("toggleTamperBtn");
  const cryptoFingerprint = document.getElementById("cryptoFingerprint");
  const cryptoVerifyBadge = document.getElementById("cryptoVerifyBadge");
  const cryptoHexOut = document.getElementById("cryptoHexOut");
  const cryptoJsonLabel = document.getElementById("cryptoJsonLabel");
  const cryptoJsonOut = document.getElementById("cryptoJsonOut");

  let useRogueKey = false;
  let lastCipherPacket = null;

  function formatGroupedHex(bytes) {
    const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, "0").toUpperCase());
    const lines = [];
    for (let i = 0; i < hex.length; i += 8) lines.push(hex.slice(i, i + 8).join(" "));
    return lines.join("\n");
  }

  async function importAesKey(keyText) {
    return window.crypto.subtle.importKey("raw", new TextEncoder().encode(keyText), { name: "AES-CBC" }, false, ["encrypt", "decrypt"]);
  }

  async function decryptAndRender() {
    if (!lastCipherPacket) return;
    const activeKeyStr = useRogueKey ? ROGUE_AES_KEY : PRIMARY_AES_KEY;
    if (cryptoFingerprint) {
      cryptoFingerprint.textContent = useRogueKey ? `Wrong key: ${ROGUE_AES_KEY}` : `Shared key: ${PRIMARY_AES_KEY}`;
    }
    try {
      const key = await importAesKey(activeKeyStr);
      const plainBuf = await window.crypto.subtle.decrypt({ name: "AES-CBC", iv: lastCipherPacket.iv }, key, lastCipherPacket.cipher);
      const parsed = JSON.parse(new TextDecoder().decode(plainBuf));
      if (cryptoVerifyBadge) {
        cryptoVerifyBadge.textContent = "Verified";
        cryptoVerifyBadge.className = "status-pill status-green";
      }
      if (cryptoJsonLabel) cryptoJsonLabel.textContent = "Decrypted JSON (AETHER_AES128_V1)";
      if (cryptoJsonOut) cryptoJsonOut.textContent = JSON.stringify(parsed, null, 2);
    } catch (_err) {
      if (cryptoVerifyBadge) {
        cryptoVerifyBadge.textContent = "Failed";
        cryptoVerifyBadge.className = "status-pill status-red";
      }
      if (cryptoJsonLabel) cryptoJsonLabel.textContent = "Decryption failed — key mismatch";
      if (cryptoJsonOut) cryptoJsonOut.textContent = `Key "${ROGUE_AES_KEY}" could not decrypt packet.`;
    }
  }

  async function runWebCryptoEncrypt() {
    if (!window.crypto || !window.crypto.subtle) {
      if (cryptoHexOut) cryptoHexOut.textContent = "WebCrypto requires HTTPS or localhost.";
      return;
    }
    const msg = (cryptoInput?.value || "SOS").trim() || "SOS";
    const payload = { v: "AETHER_AES128_V1", type: "MESSAGE", sender: "YOU", msg, ts: new Date().toISOString() };
    const iv = window.crypto.getRandomValues(new Uint8Array(16));
    const key = await importAesKey(PRIMARY_AES_KEY);
    const cipherBytes = new Uint8Array(await window.crypto.subtle.encrypt({ name: "AES-CBC", iv }, key, new TextEncoder().encode(JSON.stringify(payload))));
    const combined = new Uint8Array(iv.length + cipherBytes.length);
    combined.set(iv, 0);
    combined.set(cipherBytes, iv.length);
    lastCipherPacket = { iv, cipher: cipherBytes };
    if (cryptoHexOut) cryptoHexOut.textContent = formatGroupedHex(combined);
    await decryptAndRender();
  }

  if (encryptBtn) encryptBtn.addEventListener("click", runWebCryptoEncrypt);
  if (cryptoInput) {
    cryptoInput.addEventListener("keydown", (e) => {
      if (e.key === "Enter") {
        e.preventDefault();
        runWebCryptoEncrypt();
      }
    });
  }
  if (toggleTamperBtn) {
    toggleTamperBtn.addEventListener("click", () => {
      useRogueKey = !useRogueKey;
      toggleTamperBtn.textContent = useRogueKey ? "Restore shared key" : "Test wrong key";
      decryptAndRender();
    });
  }

  // =========================================================================
  // 4. WEB AUDIO FSK MODEM
  // =========================================================================
  const MORSE_MAP = {
    A: ".-", B: "-...", C: "-.-.", D: "-..", E: ".", F: "..-.", G: "--.",
    H: "....", I: "..", J: ".---", K: "-.-", L: ".-..", M: "--", N: "-.",
    O: "---", P: ".--.", Q: "--.-", R: ".-.", S: "...", T: "-", U: "..-",
    V: "...-", W: ".--", X: "-..-", Y: "-.--", Z: "--..",
    "0": "-----", "1": ".----", "2": "..---", "3": "...--", "4": "....-",
    "5": ".....", "6": "-....", "7": "--...", "8": "---..", "9": "----.",
    " ": "/",
  };
  const FSK_BANDS = {
    audible: { spaceHz: 1200, markHz: 2200, label: "Playing (1.2/2.2 kHz)" },
    highband: { spaceHz: 6800, markHz: 8200, label: "Playing (6.8/8.2 kHz)" },
  };

  const fskInput = document.getElementById("fskInput");
  const bandAudibleBtn = document.getElementById("bandAudibleBtn");
  const bandHighBtn = document.getElementById("bandHighBtn");
  const transmitFskBtn = document.getElementById("transmitFskBtn");
  const stopFskBtn = document.getElementById("stopFskBtn");
  const fskStatusBadge = document.getElementById("fskStatusBadge");
  const fskBinaryOut = document.getElementById("fskBinaryOut");
  const fskMorseOut = document.getElementById("fskMorseOut");
  const fskWaveform = document.getElementById("fskWaveform");
  const fskCtx = fskWaveform ? fskWaveform.getContext("2d") : null;

  let currentBand = "audible";
  let audioCtx = null;
  let activeOsc = null;
  let activeGain = null;
  let fskAnimFrame = null;
  let fskStopTimer = null;

  function encodeBinaryBits(text) {
    const clean = (text || "SOS").toUpperCase();
    return Array.from(clean, (c) => (c.charCodeAt(0) & 0xff).toString(2).padStart(8, "0"));
  }
  function encodeMorse(text) {
    return Array.from((text || "SOS").toUpperCase()).map((ch) => MORSE_MAP[ch] || "").filter(Boolean).join(" ");
  }

  function drawFskWaveform(bitsString = "", activeBitIdx = -1, phaseShift = 0) {
    if (!fskWaveform || !fskCtx) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const rect = fskWaveform.getBoundingClientRect();
    const w = Math.max(240, Math.round(rect.width || 520));
    const h = 104;
    if (fskWaveform.width !== w * dpr || fskWaveform.height !== h * dpr) {
      fskWaveform.width = w * dpr;
      fskWaveform.height = h * dpr;
    }
    const ctx = fskCtx;
    ctx.save();
    ctx.scale(dpr, dpr);
    ctx.clearRect(0, 0, w, h);
    ctx.beginPath();
    ctx.moveTo(0, h / 2);
    ctx.lineTo(w, h / 2);
    ctx.strokeStyle = "rgba(24, 24, 27, 0.10)";
    ctx.stroke();

    const previewBits = bitsString.slice(0, 64) || "01010101";
    const bitW = w / previewBits.length;
    ctx.beginPath();
    for (let x = 0; x < w; x++) {
      const bitIdx = Math.min(previewBits.length - 1, Math.floor(x / bitW));
      const cycles = previewBits[bitIdx] === "1" ? 2.4 : 1.2;
      const u = (x % bitW) / bitW;
      const amp = activeBitIdx >= 0 ? 32 : 18;
      const y = h / 2 + Math.sin((u * cycles + phaseShift) * Math.PI * 2) * amp;
      if (x === 0) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    }
    ctx.strokeStyle = "#1f5e5b";
    ctx.lineWidth = 2;
    ctx.stroke();
    ctx.restore();
  }

  function refreshFskPreview() {
    const text = fskInput?.value || "SOS";
    const bytes = encodeBinaryBits(text);
    if (fskBinaryOut) fskBinaryOut.textContent = bytes.join(" ");
    if (fskMorseOut) fskMorseOut.textContent = encodeMorse(text);
    drawFskWaveform(bytes.join(""), -1, 0);
  }

  function stopFskAudio() {
    if (fskStopTimer) {
      clearTimeout(fskStopTimer);
      fskStopTimer = null;
    }
    if (fskAnimFrame) {
      cancelAnimationFrame(fskAnimFrame);
      fskAnimFrame = null;
    }
    if (activeOsc) {
      try {
        activeOsc.stop();
        activeOsc.disconnect();
      } catch (_e) {}
      activeOsc = null;
    }
    if (activeGain) {
      try {
        activeGain.disconnect();
      } catch (_e) {}
      activeGain = null;
    }
    if (fskStatusBadge) {
      fskStatusBadge.textContent = "Ready";
      fskStatusBadge.className = "status-pill status-neutral";
    }
    refreshFskPreview();
  }

  async function startFskTransmission() {
    stopFskAudio();
    const AudioCtor = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtor) {
      if (fskStatusBadge) fskStatusBadge.textContent = "No WebAudio";
      return;
    }
    if (!audioCtx) audioCtx = new AudioCtor();
    if (audioCtx.state === "suspended") await audioCtx.resume();

    const bits = encodeBinaryBits(fskInput?.value || "SOS").join("");
    const band = FSK_BANDS[currentBand];
    const bitDur = 0.016;
    const startTime = audioCtx.currentTime + 0.03;

    const osc = audioCtx.createOscillator();
    const gain = audioCtx.createGain();
    osc.type = "sine";
    gain.gain.setValueAtTime(0.0001, audioCtx.currentTime);
    gain.gain.exponentialRampToValueAtTime(0.18, startTime + 0.01);
    for (let i = 0; i < bits.length; i++) {
      osc.frequency.setValueAtTime(bits[i] === "1" ? band.markHz : band.spaceHz, startTime + i * bitDur);
    }
    const totalSec = bits.length * bitDur;
    gain.gain.setValueAtTime(0.18, startTime + Math.max(0, totalSec - 0.015));
    gain.gain.exponentialRampToValueAtTime(0.0001, startTime + totalSec);
    osc.connect(gain);
    gain.connect(audioCtx.destination);
    osc.start(startTime);
    osc.stop(startTime + totalSec + 0.02);

    activeOsc = osc;
    activeGain = gain;
    if (fskStatusBadge) {
      fskStatusBadge.textContent = band.label;
      fskStatusBadge.className = "status-pill status-green";
    }

    const animStart = performance.now();
    const previewLen = Math.min(64, bits.length);
    const totalMs = totalSec * 1000;
    const animate = (now) => {
      const elapsed = now - animStart;
      const frac = Math.min(1, elapsed / totalMs);
      drawFskWaveform(bits, Math.floor(frac * previewLen), elapsed * 0.01);
      if (frac < 1 && activeOsc) fskAnimFrame = requestAnimationFrame(animate);
    };
    fskAnimFrame = requestAnimationFrame(animate);
    fskStopTimer = setTimeout(stopFskAudio, totalMs + 80);
  }

  if (bandAudibleBtn && bandHighBtn) {
    bandAudibleBtn.addEventListener("click", () => {
      currentBand = "audible";
      bandAudibleBtn.classList.add("active");
      bandHighBtn.classList.remove("active");
      refreshFskPreview();
    });
    bandHighBtn.addEventListener("click", () => {
      currentBand = "highband";
      bandHighBtn.classList.add("active");
      bandAudibleBtn.classList.remove("active");
      refreshFskPreview();
    });
  }
  if (fskInput) fskInput.addEventListener("input", refreshFskPreview);
  if (transmitFskBtn) transmitFskBtn.addEventListener("click", startFskTransmission);
  if (stopFskBtn) stopFskBtn.addEventListener("click", stopFskAudio);

  appendSandboxLog("SANDBOX", "log-tag-info", "Sandbox ready");
  updateRadarUI(false);
  selectRadioTab("lan");
  runWebCryptoEncrypt();
  refreshFskPreview();
})();
