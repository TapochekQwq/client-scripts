/*
 * Bed Defender: port of simpleutils' AutoDef (com.simpleutils.bedwars.autodef.AutoDef).
 * Finds the nearest bed within 12 blocks that still has gaps in the chosen layout,
 * then places each block of the layout with silent rotations, raycast-verified.
 * Turns itself off when there's nothing left to defend.
 */

// module name = file name; scripts get no scriptName global
String scriptName = "BedDefender";

String[] MODES = {"Wool1Layer", "EndWoolCorners", "EndWoolCorners2", "EndGlassNoCorners",
                  "WoodWoolCorners", "EndGlassWool", "EndWoodLongCorners", "EndWoolLong"};

// DefenseData: {block, x, y, z} relative to the bed's foot, facing north
String W = "wool", E = "end_stone", G = "stained_glass", P = "planks";
Object[][][] DEFENSES = {
    {{W,-1,0,0},{W,-1,0,1},{W,0,0,2},{W,1,0,0},{W,1,0,1},{W,0,1,1},{W,0,1,0},{W,0,0,-1}},
    {{E,0,0,2},{W,0,0,3},{W,0,0,-2},{E,0,0,-1},{W,1,0,-1},{W,1,1,-1},{W,0,1,-1},{W,-1,0,-1},{W,-1,1,-1},{E,-2,0,0},{E,-2,0,1},{E,-1,0,0},{E,-1,0,1},{W,-1,1,0},{W,-1,1,1},{W,-1,0,2},{E,2,0,0},{E,2,0,1},{E,1,0,0},{E,1,0,1},{W,1,1,0},{W,1,1,1},{W,1,0,2},{E,0,1,0},{E,0,1,1},{W,0,2,0},{W,0,2,1},{W,-1,1,2},{W,1,1,2},{W,0,1,2}},
    {{E,-2,0,0},{E,-2,0,1},{E,-1,0,0},{E,-1,0,1},{E,0,0,2},{E,1,0,0},{E,1,0,1},{E,2,0,0},{E,2,0,1},{E,0,1,1},{E,0,1,0},{E,0,0,-1},{W,1,0,-1},{W,0,1,-1},{W,0,0,-2},{W,-1,0,-1},{W,1,1,1},{W,1,1,0},{W,1,1,-1},{W,0,2,1},{W,0,2,0},{W,-1,1,1},{W,-1,1,0},{W,-1,1,-1},{W,-1,0,2},{W,-1,1,2},{W,0,1,2},{W,1,1,2},{W,1,0,2},{W,0,0,3}},
    {{E,0,0,2},{G,0,0,3},{G,-1,0,-1},{G,0,0,-2},{G,1,0,-1},{E,0,0,-1},{E,-2,0,0},{E,-2,0,1},{E,-1,0,0},{E,-1,0,1},{E,2,0,0},{E,2,0,1},{E,1,0,0},{E,1,0,1},{G,-1,1,0},{G,-1,1,1},{G,-1,0,2},{G,0,1,-1},{G,1,1,0},{G,1,1,1},{G,1,0,2},{E,0,1,0},{E,0,1,1},{G,0,2,0},{G,0,2,1},{G,0,1,2}},
    {{P,-1,0,-1},{P,-1,0,0},{P,-1,0,1},{P,-1,0,2},{P,1,0,-1},{P,1,0,0},{P,1,0,1},{P,1,0,2},{P,0,0,2},{P,0,0,3},{P,0,0,-2},{P,0,0,-1},{P,0,1,-1},{P,0,1,0},{P,0,1,1},{P,0,1,2},{W,-2,0,0},{W,-2,0,1},{W,-1,1,-1},{W,-1,1,0},{W,-1,1,1},{W,-1,1,2},{W,0,2,0},{W,0,2,1},{W,1,1,-1},{W,1,1,0},{W,1,1,1},{W,1,1,2},{W,2,0,0},{W,2,0,1}},
    {{E,-2,0,0},{E,-2,0,1},{E,-1,0,0},{E,-1,0,1},{E,0,0,2},{E,1,0,0},{E,1,0,1},{E,2,0,0},{E,2,0,1},{E,0,1,1},{E,0,1,0},{E,0,0,-1},{G,1,0,-1},{G,0,1,-1},{G,0,0,-2},{G,-1,0,-1},{G,1,1,1},{G,1,1,0},{G,0,2,1},{G,0,2,0},{G,-1,1,1},{G,-1,1,0},{G,-1,0,2},{G,0,1,2},{G,1,0,2},{G,0,0,3},{W,-3,0,0},{W,-3,0,1},{W,-2,0,2},{W,-2,1,0},{W,-2,1,1},{W,-1,1,2},{W,-1,0,3},{W,0,1,3},{W,0,0,4},{W,1,0,3},{W,1,1,2},{W,2,1,0},{W,2,1,1},{W,2,0,2},{W,3,0,0},{W,3,0,1},{W,1,2,0},{W,1,2,1},{W,0,2,2},{W,-1,2,0},{W,-1,2,1},{W,-2,0,-1},{W,-1,0,-2},{W,0,0,-3},{W,1,0,-2},{W,2,0,-1},{W,1,1,-1},{W,0,1,-2},{W,-1,1,-1},{W,0,2,-1},{W,0,3,0},{W,0,3,1}},
    {{E,0,0,2},{E,-1,0,-1},{E,-1,0,0},{E,-1,0,1},{E,0,0,-2},{E,0,0,-1},{E,1,0,-1},{E,1,0,0},{E,1,0,1},{E,0,1,-1},{E,0,1,0},{E,0,1,1},{P,-2,0,0},{P,-2,0,1},{P,-1,1,-1},{P,-1,1,0},{P,-1,1,1},{P,0,2,0},{P,0,2,1},{P,1,1,-1},{P,1,1,0},{P,1,1,1},{P,2,0,0},{P,2,0,1},{P,1,0,2},{P,0,1,2},{P,0,0,3},{P,-1,0,2}},
    {{E,0,0,2},{E,-1,0,-1},{E,-1,0,0},{E,-1,0,1},{E,0,0,-2},{E,0,0,-1},{E,1,0,-1},{E,1,0,0},{E,1,0,1},{E,0,1,-1},{E,0,1,0},{E,0,1,1},{W,-2,0,-1},{W,-2,0,0},{W,-2,0,1},{W,-1,1,-1},{W,-1,1,0},{W,-1,1,1},{W,0,2,-1},{W,0,2,0},{W,0,2,1},{W,1,1,-1},{W,1,1,0},{W,1,1,1},{W,2,0,-1},{W,2,0,0},{W,2,0,1},{W,-1,0,2},{W,0,1,2},{W,0,0,3},{W,1,0,2},{W,1,0,-2},{W,0,1,-2},{W,0,0,-3},{W,-1,0,-2}}
};

String[] FACES = {"DOWN", "UP", "SOUTH", "NORTH", "WEST", "EAST"};
int[] FDX = {0, 0, 0, 0, 1, -1};   // support offset from target, per face clicked
int[] FDY = {1, -1, 0, 0, 0, 0};
int[] FDZ = {0, 0, -1, 1, 0, 0};

double RANGE = 4.5;

Object[][] defense;
int currentMode = -1;
int index, workIndex;
boolean started;
int[] origin;
String lockedDir = "";
int[] renderTarget, placeTarget, placeSupport;
String placeFacing;
double[] placeHit;
float placeAimYaw, placeAimPitch;
float serverYaw, serverPitch, silentYaw, silentPitch, lastSentYaw, lastSentPitch;
boolean silentActive, hasSentLook, placedThisTick;
int swapTicks, aimTicks, sneakTicks, flagIgnoreTicks;
boolean sneaked;
HashMap<String, Integer> pending = new HashMap<>();
boolean showingProgress, progressCompleted;
int fadeTicks, showAfterTicks;

void onLoad() {
    modules.registerSlider("Mode", "", 0, MODES);
    modules.registerButton("Only top beds", true);
    modules.registerButton("HUD", true);
    modules.registerButton("Debug", false);
    modules.registerSlider("Delay after swap", " ticks", 0, 0, 10, 1);
    modules.registerSlider("Delay after aim", " ticks", 0, 0, 10, 1);
    modules.registerSlider("Sneak hold", " ticks", 5, 1, 20, 1);
    modules.registerSlider("FOV", "", 180, 0, 180, 1);
    modules.registerSlider("Rotation tolerance", "", 25, 1, 45, 1);
}

void onEnable() {
    resetState();
    currentMode = (int) modules.getSlider(scriptName, "Mode");
    defense = DEFENSES[currentMode];
    Entity p = client.getPlayer();
    if (p != null) {
        serverYaw = silentYaw = lastSentYaw = p.getYaw();
        serverPitch = silentPitch = lastSentPitch = p.getPitch();
    }
    hasSentLook = false;
    silentActive = false;
}

void onDisable() {
    if (sneaked) keybinds.setPressed("sneak", false);
    sneaked = false;
    clearPlacement();
    silentActive = false;
    showingProgress = false;
}

void resetState() {
    index = 0; workIndex = 0; started = false; sneaked = false; lockedDir = "";
    origin = null; renderTarget = null;
    aimTicks = 0; swapTicks = 0;
    showingProgress = false; progressCompleted = false; fadeTicks = 0; showAfterTicks = 0;
    clearPlacement();
    pending.clear();
    flagIgnoreTicks = 5;
}

void clearPlacement() {
    placeSupport = null; placeFacing = null; placeTarget = null; placeHit = null;
    placeAimYaw = 0; placeAimPitch = 0;
}

void disableSelf() { modules.disable(scriptName); }

// ---------------------------------------------------------------- tick

void onPreUpdate() {
    placedThisTick = false;
    tickPendingChecks();
    if (flagIgnoreTicks > 0) flagIgnoreTicks--;
    if (!client.getScreen().isEmpty()) { silentActive = false; return; }

    normalizeYaws();
    if (swapTicks > 0) swapTicks--;
    if (aimTicks > 0) aimTicks--;

    updateAim();
    if (!modules.isEnabled(scriptName)) return;

    if (tryPlace()) {
        placedThisTick = true;
        silentActive = true;
    }
    updateSneak();
}

void onPreMotion(PlayerState s) {
    if (!client.getScreen().isEmpty()) return;
    if (silentActive) {
        s.yaw = silentYaw;
        s.pitch = silentPitch;
    }
    serverYaw = lastSentYaw = s.yaw;
    serverPitch = lastSentPitch = s.pitch;
    hasSentLook = true;
}

// Movement fix (simpleutils SilentMoveFixInput + MoveUtil.fixStrafe).
// Grim simulates movement with the yaw from our C03. With a silent yaw we must
// move along that yaw too, and remap WASD so the walk direction stays close
// to where the camera points; otherwise every tick fails Simulation.
Float getMovementYaw(float yaw) {
    return silentActive ? silentYaw : null;
}

void onPostPlayerInput() {
    if (!silentActive || !client.getScreen().isEmpty()) return;
    int fwd = (keybinds.isPressed("forward") ? 1 : 0) - (keybinds.isPressed("back") ? 1 : 0);
    int left = (keybinds.isPressed("left") ? 1 : 0) - (keybinds.isPressed("right") ? 1 : 0);
    if (fwd == 0 && left == 0) return;
    float cam = client.getPlayer().getYaw();
    if (fwd < 0) cam += 180f;
    if (left != 0) cam += -90f * (fwd == 0 ? 1f : 0.5f * Math.signum(fwd)) * Math.signum(left);
    float d = wrap(wrap(cam) - silentYaw + 22.5f);
    float f = 0, st = 0;
    switch ((int) (d + 180f) / 45 % 8) {
        case 0: f = -1; st = 0; break;
        case 1: f = -1; st = 1; break;
        case 2: f = 0;  st = 1; break;
        case 3: f = 1;  st = 1; break;
        case 4: f = 1;  st = 0; break;
        case 5: f = 1;  st = -1; break;
        case 6: f = 0;  st = -1; break;
        case 7: f = -1; st = -1; break;
    }
    if (client.isSneak()) { f *= 0.3f; st *= 0.3f; }
    client.setForward(f);
    client.setStrafe(st);
}

boolean onMouse(int button, boolean pressed, int x, int y) {
    // block manual left/right clicks while defending
    return !((button == 0 || button == 1) && pressed);
}

boolean onPacketReceived(SPacket packet) {
    if (packet instanceof S08) {
        S08 s = (S08) packet;
        serverYaw = silentYaw = lastSentYaw = s.yaw;
        serverPitch = silentPitch = lastSentPitch = s.pitch;
        hasSentLook = true;
        silentActive = true;
        if (flagIgnoreTicks <= 0 && started) debug("&cMovement flag &7(server setback / rubberband)");
    } else if (packet instanceof S23) {
        S23 s = (S23) packet;
        String key = key((int) s.position.x, (int) s.position.y, (int) s.position.z);
        if (pending.containsKey(key)) {
            pending.remove(key);
            if (s.block == null || "air".equals(s.block.name)) {
                rewindTo(new int[]{(int) s.position.x, (int) s.position.y, (int) s.position.z});
            }
        }
    }
    return true;
}

// ---------------------------------------------------------------- target selection

void updateAim() {
    int mode = (int) modules.getSlider(scriptName, "Mode");
    if (mode != currentMode) {
        currentMode = mode;
        defense = DEFENSES[mode];
        index = 0; started = false; origin = null;
        clearPlacement();
    }
    if (!started) {
        int[] bed = findUnprotectedBed(12);
        if (bed == null) { debug("No bed to defend"); disableSelf(); return; }
        origin = bed;
        lockedDir = directionFromBed(bed);
        started = true;
        index = 0;
    }
    skipFilled();
    if (index >= defense.length) {
        int[] bed = findUnprotectedBed(12);
        if (bed == null) { disableSelf(); clearPlacement(); return; }
        origin = bed;
        lockedDir = directionFromBed(bed);
        index = 0;
        clearPlacement();
        skipFilled();
        if (index >= defense.length) { disableSelf(); clearPlacement(); return; }
    }
    setupTarget();
}

void skipFilled() {
    while (index < defense.length && !isAir(targetAt(index))) index++;
}

int pickWorkIndex() {
    skipFilled();
    if (defense == null || origin == null || index >= defense.length) return -1;
    int n = findNextInOrder(index, false);
    if (n >= 0) return n;
    n = findNextInOrder(index, true);
    if (n >= 0) return n;
    return index;
}

int findNextInOrder(int from, boolean allowFeet) {
    for (int i = from; i < defense.length; i++) {
        int[] t = targetAt(i);
        if (!isAir(t) || playerBlocks(t) || (!allowFeet && aroundFeet(t))) continue;
        return i;
    }
    return -1;
}

boolean setupTarget() {
    workIndex = pickWorkIndex();
    if (workIndex < 0) return false;
    int[] t = targetAt(workIndex);
    renderTarget = t;
    placeTarget = t;
    if (playerBlocks(t)) { clearPlacement(); placeTarget = t; return false; }
    int slot = findSlot((String) defense[workIndex][0]);
    if (slot == -1) { clearPlacement(); placeTarget = t; return false; }
    if (inventory.getSlot() != slot) {
        if (placedThisTick) return false;
        inventory.setSlot(slot);
        swapTicks = (int) modules.getSlider(scriptName, "Delay after swap");
    }
    updatePlacementTracking(t);
    // sneak when clicking a bed so it doesn't open/sleep
    if (placeSupport != null && !sneaked && "bed".equals(blockName(placeSupport))) {
        keybinds.setPressed("sneak", true);
        sneaked = true;
        sneakTicks = (int) modules.getSlider(scriptName, "Sneak hold");
    }
    return true;
}

void updateSneak() {
    if (!sneaked) return;
    if (sneakTicks > 0) sneakTicks--;
    else { keybinds.setPressed("sneak", false); sneaked = false; }
}

int findSlot(String block) {
    for (int i = 0; i < 9; i++) {
        ItemStack s = inventory.getStackInSlot(i);
        if (s != null && block.equals(s.name)) return i;
    }
    return -1;
}

// ---------------------------------------------------------------- placement search

void updatePlacementTracking(int[] t) {
    placeTarget = t;
    if (!placementStale(t)) {
        if (!currentHitValid(t) && !refreshHitOnFace(t)) placeHit = faceHitPoint(placeSupport, placeFacing);
        refreshAim();
        stepRotation(placeAimYaw, placeAimPitch);
        return;
    }
    if (findPlacement(t)) { stepRotation(placeAimYaw, placeAimPitch); return; }
    // nothing reachable: look at the target's centre
    double[] eye = eye();
    float[] r = rotationsTo(eye, t[0] + 0.5, t[1] + 0.5, t[2] + 0.5);
    stepRotation(unwrapYaw(r[0], aimYaw()), clampPitch(r[1]));
}

boolean placementStale(int[] t) {
    if (placeSupport == null || placeFacing == null || placeTarget == null) return true;
    if (!same(placeTarget, t)) return true;
    if (isAir(placeSupport)) return true;
    return !same(offset(placeSupport, placeFacing), t);
}

boolean currentHitValid(int[] t) {
    if (placeHit == null || placeSupport == null || placeFacing == null) return false;
    float[] r = rotationsTo(eye(), placeHit[0], placeHit[1], placeHit[2]);
    Object[] hit = client.raycastBlock(RANGE, unwrapYaw(r[0], aimYaw()), r[1]);
    return hitsFace(hit, placeSupport, placeFacing, t);
}

boolean refreshHitOnFace(int[] t) {
    if (placeSupport == null || placeFacing == null) return false;
    double[] eye = eye();
    double best = Double.MAX_VALUE;
    double[] bestHit = null;
    float by = placeAimYaw, bp = placeAimPitch;
    for (int i = 0; i <= 5; i++) {
        for (int j = 0; j <= 5; j++) {
            double[] pt = facePoint(placeSupport, placeFacing, j * 0.2, i * 0.2, 0.05);
            double d = distSq(eye, pt);
            if (d > 20.25 || d >= best) continue;
            float[] r = rotationsTo(eye, pt[0], pt[1], pt[2]);
            float y = unwrapYaw(r[0], aimYaw());
            Object[] hit = client.raycastBlock(RANGE, y, r[1]);
            if (!hitsFace(hit, placeSupport, placeFacing, t)) continue;
            best = d;
            bestHit = absHit(hit);
            by = y; bp = r[1];
        }
    }
    if (bestHit == null) return false;
    placeHit = bestHit; placeAimYaw = by; placeAimPitch = bp;
    return true;
}

void refreshAim() {
    if (placeHit == null) return;
    float[] r = rotationsTo(eye(), placeHit[0], placeHit[1], placeHit[2]);
    float y = unwrapYaw(r[0], aimYaw());
    float p = clampPitch(r[1]);
    if (placeSupport != null && Math.abs(wrap(y - placeAimYaw)) > 90 && Math.abs(p - placeAimPitch) > 45) return;
    placeAimYaw = y; placeAimPitch = p;
}

boolean findPlacement(int[] t) {
    double[] eye = eye();
    float fov = (float) modules.getSlider(scriptName, "FOV");
    boolean anyFov = fov >= 180;
    boolean onlyTop = modules.getButton(scriptName, "Only top beds");
    float baseYaw = normYaw(aimYaw()), basePitch = aimPitch();
    double lo = 0.05 + 0.001, hi = 1.0 - 0.05 - 0.001;

    boolean found = false;
    double bestScore = Double.MAX_VALUE;
    float fy = 0, fp = 0;
    double[] fhit = null;

    for (int f = 0; f < 6; f++) {
        String face = FACES[f];
        int[] sup = {t[0] + FDX[f], t[1] + FDY[f], t[2] + FDZ[f]};
        if (isAir(sup)) continue;
        String supName = blockName(sup);
        if (onlyTop && supName.equals("bed") && !face.equals("UP")) continue;
        for (int j = 0; j <= 5; j++) {
            boolean even = (j & 1) == 0;
            double v = j * 0.2;
            for (int k = 0; k <= 5; k++) {
                double u = even ? k * 0.2 : 1.0 - k * 0.2;
                double x, y, z;
                if (f < 2)      { x = sup[0] + u; z = sup[2] + v; y = sup[1] + (f == 1 ? hi : lo); }
                else if (f < 4) { x = sup[0] + u; y = sup[1] + v; z = sup[2] + (f == 2 ? hi : lo); }
                else            { z = sup[2] + u; y = sup[1] + v; x = sup[0] + (f == 5 ? hi : lo); }
                double[] pt = {x, y, z};
                if (distSq(eye, pt) > 20.25 || !clearRay(eye, pt, sup)) continue;
                float[] r = rotationsTo(eye, x, y, z);
                float ry = r[0], rp = r[1];
                if (!anyFov && (Math.abs(wrapDelta(baseYaw, ry)) > fov || Math.abs(rp - basePitch) > fov)) continue;
                if (Math.abs(rp) > 90) continue;
                float uy = unwrapYaw(ry, aimYaw());
                Object[] hit = client.raycastBlock(RANGE, uy, rp);
                if (!hitsFace(hit, sup, face, t)) continue;
                if (!rayHitsBlock(sup, uy, rp)) continue;
                double score = Math.abs(wrapDelta(normYaw(aimYaw()), ry)) + Math.abs(rp - aimPitch()) + (face.equals("UP") ? -0.25 : 0);
                if (found && score >= bestScore) continue;
                found = true;
                bestScore = score;
                fy = uy; fp = rp;
                fhit = absHit(hit);
            }
        }
    }
    if (!found) return false;

    // keep the current aim if it still works and the new one is a big swing away
    if (placeSupport != null && placeHit != null && Math.abs(wrap(fy - placeAimYaw)) > 120) {
        Object[] cur = client.raycastBlock(RANGE, placeAimYaw, placeAimPitch);
        if (cur != null && same(offset(blockOf(cur), (String) cur[2]), t) && rayHitsBlock(blockOf(cur), placeAimYaw, placeAimPitch)) return true;
    }
    Object[] hit = client.raycastBlock(RANGE, fy, fp);
    if (hit == null) return false;
    placeSupport = blockOf(hit);
    placeFacing = (String) hit[2];
    placeAimYaw = fy; placeAimPitch = fp;
    placeHit = fhit;
    return true;
}

boolean tryPlace() {
    if (placeTarget == null || playerBlocks(placeTarget)) return false;
    if (swapTicks > 0 || aimTicks > 0) return false;
    if (!silentActive && !hasSentLook) return false;
    float y = silentActive ? silentYaw : lastSentYaw;
    float p = silentActive ? silentPitch : lastSentPitch;
    float tol = (float) modules.getSlider(scriptName, "Rotation tolerance");
    if (Math.abs(wrap(y - placeAimYaw)) > tol || Math.abs(p - placeAimPitch) > tol) return false;
    Object[] hit = client.raycastBlock(RANGE, y, p);
    if (hit == null) return false;
    int[] sup = blockOf(hit);
    String face = (String) hit[2];
    if (!same(offset(sup, face), placeTarget) || !confirmedSupport(sup)) return false;
    if (modules.getButton(scriptName, "Only top beds") && blockName(sup).equals("bed") && !face.equals("UP")) return false;
    if (!rayHitsBlock(sup, y, p)) return false;
    if (client.getPlayer().getHeldItem() == null) return false;
    double[] abs = absHit(hit);
    if (!client.placeBlock(new Vec3(sup[0], sup[1], sup[2]), face, new Vec3(abs[0], abs[1], abs[2]))) {
        debug("Place failed client-side (right-click rejected)");
        return false;
    }
    client.swing();
    silentYaw = serverYaw = y;
    silentPitch = serverPitch = p;
    if (workIndex <= index) index = workIndex + 1;
    skipFilled();
    aimTicks = (int) modules.getSlider(scriptName, "Delay after aim");
    pending.put(key(placeTarget[0], placeTarget[1], placeTarget[2]), 12);
    placeSupport = null; placeFacing = null; placeHit = null;
    placeAimYaw = 0; placeAimPitch = 0;
    return true;
}

// ---------------------------------------------------------------- rotations

void stepRotation(float yaw, float pitch) {
    if (placedThisTick) return;
    // the original's rotation speed is a fixed 180/tick, i.e. it always snaps
    float base = silentActive ? silentYaw : serverYaw;
    silentYaw = sanitizeYaw(unwrapYaw(normYaw(yaw), base), base);
    silentPitch = clampPitch(pitch);
    silentActive = true;
}

float aimYaw() { return silentActive ? silentYaw : serverYaw; }
float aimPitch() { return silentActive ? silentPitch : serverPitch; }

void normalizeYaws() {
    float y = client.getPlayer().getYaw();
    silentYaw = y + wrap(silentYaw - y);
    serverYaw = y + wrap(serverYaw - y);
}

float sanitizeYaw(float f, float base) {
    float u = unwrapYaw(wrap(f), base);
    if (Math.abs(u - base) > 180 || Math.abs(u) > 360) return base + wrap(u - base);
    return u;
}

float[] rotationsTo(double[] eye, double x, double y, double z) {
    double dx = x - eye[0], dy = y - eye[1], dz = z - eye[2];
    double h = Math.sqrt(dx * dx + dz * dz);
    float yaw = normYaw((float) Math.toDegrees(Math.atan2(dz, dx)) - 90f);
    float pitch = (float) Math.toDegrees(-Math.atan2(dy, h));
    return new float[]{yaw, pitch};
}

float wrap(float f) {
    f %= 360f;
    if (f >= 180f) f -= 360f;
    if (f < -180f) f += 360f;
    return f;
}
float normYaw(float f) { f = (f % 360f + 360f) % 360f; return f > 180f ? f - 360f : f; }
float wrapDelta(float a, float b) { return wrap(b - a); }
float unwrapYaw(float f, float ref) { return ref + (((f - ref + 180f) % 360f + 360f) % 360f - 180f); }
float clampPitch(float p) { return Math.max(-90f, Math.min(90f, p)); }

// ---------------------------------------------------------------- geometry

double[] eye() {
    Entity p = client.getPlayer();
    Vec3 pos = p.getPosition();
    return new double[]{pos.x, pos.y + p.getEyeHeight(), pos.z};
}

double distSq(double[] a, double[] b) {
    double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
    return dx * dx + dy * dy + dz * dz;
}

int[] blockOf(Object[] hit) {
    Vec3 b = (Vec3) hit[0];
    return new int[]{(int) Math.floor(b.x), (int) Math.floor(b.y), (int) Math.floor(b.z)};
}

double[] absHit(Object[] hit) {
    Vec3 b = (Vec3) hit[0], o = (Vec3) hit[1];
    return new double[]{b.x + o.x, b.y + o.y, b.z + o.z};
}

boolean hitsFace(Object[] hit, int[] sup, String face, int[] t) {
    if (hit == null) return false;
    int[] b = blockOf(hit);
    String f = (String) hit[2];
    return same(b, sup) && f.equals(face) && same(offset(b, f), t);
}

int[] offset(int[] p, String face) {
    switch (face) {
        case "UP":    return new int[]{p[0], p[1] + 1, p[2]};
        case "DOWN":  return new int[]{p[0], p[1] - 1, p[2]};
        case "NORTH": return new int[]{p[0], p[1], p[2] - 1};
        case "SOUTH": return new int[]{p[0], p[1], p[2] + 1};
        case "WEST":  return new int[]{p[0] - 1, p[1], p[2]};
        case "EAST":  return new int[]{p[0] + 1, p[1], p[2]};
    }
    return p;
}

double[] faceHitPoint(int[] b, String face) {
    return facePoint(b, face, 0.5, 0.5, 0.05);
}

// point on a block face; u/v span the face, inset pulls it slightly inside
double[] facePoint(int[] b, String face, double u, double v, double inset) {
    switch (face) {
        case "UP":    return new double[]{b[0] + u, b[1] + 1 - inset, b[2] + v};
        case "DOWN":  return new double[]{b[0] + u, b[1] + inset, b[2] + v};
        case "NORTH": return new double[]{b[0] + u, b[1] + v, b[2] + inset};
        case "SOUTH": return new double[]{b[0] + u, b[1] + v, b[2] + 1 - inset};
        case "WEST":  return new double[]{b[0] + inset, b[1] + v, b[2] + u};
        case "EAST":  return new double[]{b[0] + 1 - inset, b[1] + v, b[2] + u};
    }
    return new double[]{b[0] + 0.5, b[1] + 0.5, b[2] + 0.5};
}

boolean clearRay(double[] eye, double[] pt, int[] sup) {
    double dx = pt[0] - eye[0], dy = pt[1] - eye[1], dz = pt[2] - eye[2];
    int n = Math.max(1, (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) / 0.08));
    for (int i = 1; i < n; i++) {
        double t = (double) i / n;
        int[] c = {(int) Math.floor(eye[0] + dx * t), (int) Math.floor(eye[1] + dy * t), (int) Math.floor(eye[2] + dz * t)};
        if (same(c, sup) || isAir(c)) continue;
        return false;
    }
    return true;
}

// Grim-style check: does the look ray actually pass through the clicked block (shrunk by 0.03)?
boolean rayHitsBlock(int[] b, float yaw, float pitch) {
    double[] o = eye();
    double ry = Math.toRadians(yaw), rp = Math.toRadians(pitch);
    double[] d = {-Math.sin(ry) * Math.cos(rp) * RANGE, -Math.sin(rp) * RANGE, Math.cos(ry) * Math.cos(rp) * RANGE};
    double tmin = 0, tmax = 1;
    for (int a = 0; a < 3; a++) {
        double mn = b[a] + 0.03, mx = b[a] + 0.97;
        if (Math.abs(d[a]) < 1e-9) {
            if (o[a] < mn || o[a] > mx) return false;
            continue;
        }
        double t1 = (mn - o[a]) / d[a], t2 = (mx - o[a]) / d[a];
        if (t1 > t2) { double tt = t1; t1 = t2; t2 = tt; }
        tmin = Math.max(tmin, t1);
        tmax = Math.min(tmax, t2);
        if (tmin > tmax) return false;
    }
    return true;
}

boolean playerBlocks(int[] b) { return playerOverlaps(b, 0.3); }

boolean aroundFeet(int[] b) {
    Vec3 pos = client.getPlayer().getPosition();
    if (b[1] + 1.0 > pos.y + 0.9) return false;
    return playerOverlaps(b, 0.75);
}

boolean playerOverlaps(int[] b, double halfWidth) {
    Entity p = client.getPlayer();
    Vec3 pos = p.getPosition();
    return pos.x + halfWidth > b[0] && pos.x - halfWidth < b[0] + 1
        && pos.y + p.getHeight() > b[1] && pos.y < b[1] + 1
        && pos.z + halfWidth > b[2] && pos.z - halfWidth < b[2] + 1;
}

boolean same(int[] a, int[] b) { return a[0] == b[0] && a[1] == b[1] && a[2] == b[2]; }

// ---------------------------------------------------------------- world

String blockName(int[] b) {
    Block bl = world.getBlockAt(b[0], b[1], b[2]);
    return bl == null ? "air" : bl.name;
}

boolean isAir(int[] b) { return blockName(b).equals("air"); }

boolean confirmedSupport(int[] b) {
    String n = blockName(b);
    if (n.equals("air") || n.contains("water") || n.contains("lava")) return false;
    return !pending.containsKey(key(b[0], b[1], b[2]));
}

String key(int x, int y, int z) { return x + "," + y + "," + z; }

int[] targetAt(int i) {
    Object[] e = defense[i];
    int[] r = rotateOffset((Integer) e[1], (Integer) e[2], (Integer) e[3], lockedDir);
    return new int[]{origin[0] + r[0], origin[1] + r[1], origin[2] + r[2]};
}

int[] rotateOffset(int x, int y, int z, String dir) {
    switch (dir) {
        case "south": return new int[]{-x, y, -z};
        case "east":  return new int[]{-z, y, x};
        case "west":  return new int[]{z, y, -x};
    }
    return new int[]{x, y, z};
}

String directionFromBed(int[] b) {
    switch (world.getBlockAt(b[0], b[1], b[2]).variant) {
        case 0: case 10: return "north";
        case 2: case 8:  return "south";
        case 3: case 9:  return "west";
        case 1: case 11: return "east";
    }
    return "";
}

// returns {head, foot} for the bed half at b
int[][] bedHeadAndFoot(int[] b) {
    int x = b[0], y = b[1], z = b[2];
    switch (world.getBlockAt(x, y, z).variant) {
        case 0:  return new int[][]{{x, y, z + 1}, b};
        case 1:  return new int[][]{{x - 1, y, z}, b};
        case 2:  return new int[][]{{x, y, z - 1}, b};
        case 3:  return new int[][]{{x + 1, y, z}, b};
        case 8:  return new int[][]{b, {x, y, z - 1}};
        case 9:  return new int[][]{b, {x + 1, y, z}};
        case 10: return new int[][]{b, {x, y, z + 1}};
        case 11: return new int[][]{b, {x - 1, y, z}};
    }
    return null;
}

int[] findUnprotectedBed(int r) {
    Vec3 pos = client.getPlayer().getPosition();
    int px = (int) Math.floor(pos.x), py = (int) Math.floor(pos.y), pz = (int) Math.floor(pos.z);
    double[] me = {pos.x, pos.y, pos.z};
    HashSet<String> seen = new HashSet<>();
    for (int x = px - r; x <= px + r; x++) {
        for (int y = py - r; y <= py + r; y++) {
            for (int z = pz - r; z <= pz + r; z++) {
                Block bl = world.getBlockAt(x, y, z);
                if (bl == null || !"bed".equals(bl.name)) continue;
                int[][] hf = bedHeadAndFoot(new int[]{x, y, z});
                if (hf == null) continue;
                if (!seen.add(key(hf[0][0], hf[0][1], hf[0][2]) + "|" + key(hf[1][0], hf[1][1], hf[1][2]))) continue;
                double dh = distSq(new double[]{hf[0][0] + 0.5, hf[0][1] + 0.5, hf[0][2] + 0.5}, me);
                double df = distSq(new double[]{hf[1][0] + 0.5, hf[1][1] + 0.5, hf[1][2] + 0.5}, me);
                int[] pick = dh > df ? hf[0] : hf[1];
                if (bedNeedsDefense(pick)) return pick;
            }
        }
    }
    return null;
}

boolean bedNeedsDefense(int[] b) {
    String dir = directionFromBed(b);
    for (Object[] e : defense) {
        int[] r = rotateOffset((Integer) e[1], (Integer) e[2], (Integer) e[3], dir);
        if (isAir(new int[]{b[0] + r[0], b[1] + r[1], b[2] + r[2]})) return true;
    }
    return false;
}

// placements the server never confirmed get retried
void tickPendingChecks() {
    if (pending.isEmpty()) return;
    Iterator<Map.Entry<String, Integer>> it = pending.entrySet().iterator();
    while (it.hasNext()) {
        Map.Entry<String, Integer> e = it.next();
        String[] s = e.getKey().split(",");
        int[] b = {Integer.parseInt(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2])};
        if (!isAir(b)) { it.remove(); continue; }
        int n = e.getValue() - 1;
        if (n <= 0) { it.remove(); rewindTo(b); continue; }
        e.setValue(n);
    }
}

void rewindTo(int[] b) {
    if (origin == null || defense == null) return;
    for (int i = 0; i < defense.length; i++) {
        if (!same(targetAt(i), b)) continue;
        if (i < index) index = i;
        return;
    }
}

void debug(String msg) {
    if (modules.getButton(scriptName, "Debug")) client.print("&dBed Defender &7> " + msg);
}

// ---------------------------------------------------------------- rendering

void onRenderWorld(float partialTicks) {
    if (renderTarget == null) return;
    render.block(renderTarget[0], renderTarget[1], renderTarget[2], 0xC800FF00, true, true);
}

void onRenderTick(float partialTicks) {
    if (!modules.getButton(scriptName, "HUD") || !client.getScreen().isEmpty()) return;
    updateProgress();
    if (!showingProgress) return;
    String text = String.format("%.1f%%", percent());
    int[] size = client.getDisplaySize();
    float x = size[0] / 2f - render.getFontWidth(text) / 2f;
    float y = size[1] / 2f - 20f;
    float alpha = fadeTicks > 0 ? 1f - fadeTicks / 40f : 1f;
    render.text(text, x, y, 1f, ((int) (alpha * 255) << 24) | 0xFFFFFF, true);
}

void updateProgress() {
    if (!started || defense == null || defense.length == 0) {
        showingProgress = false; progressCompleted = false; fadeTicks = 0; showAfterTicks = 0;
        return;
    }
    if (index > 0 && index < defense.length) {
        showingProgress = true; progressCompleted = false; fadeTicks = 0; showAfterTicks = 40;
    } else if (origin != null && index == 0) {
        showingProgress = true; progressCompleted = false; fadeTicks = 0;
    } else if (index == defense.length) {
        if (!progressCompleted) { progressCompleted = true; fadeTicks = 0; showAfterTicks = 40; }
        if (showAfterTicks > 0) { showingProgress = true; showAfterTicks--; }
        else if (fadeTicks < 40) { showingProgress = true; fadeTicks++; }
        else showingProgress = false;
    } else {
        showingProgress = false; progressCompleted = false; fadeTicks = 0; showAfterTicks = 0;
    }
}

float percent() {
    if (defense == null || origin == null || defense.length == 0) return 0;
    int n = 0;
    for (int i = 0; i < defense.length; i++) if (!isAir(targetAt(i))) n++;
    return (float) n / defense.length * 100f;
}
