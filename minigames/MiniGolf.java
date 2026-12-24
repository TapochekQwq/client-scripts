// Mini Golf - a Raven B4 script minigame
// Press U while looking at a flat open area to place the course.
// Aim with the crosshair, middle click to charge, middle click again to putt.

double startX = 0, startY = 0, startZ = 0;
boolean isSpawned = false;

double dirX = 0, dirZ = 1;
double perpX = 1, perpZ = 0;

final double COURSE_W = 8.0;
final double COURSE_L = 14.0;
final double COURSE_DIST = 8.0;
final double GREEN_Y = 0.14;
final double BALL_R = 0.13;
final double HOLE_R = 0.22;

double ballU = 0, ballV = -6.0;
double ballPrevU = 0, ballPrevV = -6.0;
double ballVelU = 0, ballVelV = 0;
boolean ballActive = false;
double ballRoll = 0;
double lastSafeU = 0, lastSafeV = -6.0;

double holeU = 0, holeV = 5.0;
int hole = 1;
int strokes = 0;
int totalStrokes = 0;
boolean won = false;

final int MG_AIM = 0;
final int MG_CHARGE = 1;
final int MG_ROLL = 2;
final int MG_SINK = 3;
final int MG_OVER = 4;
int gameState = MG_AIM;
int pauseTicks = 0;

double chargePower = 50;
double smoothCharge = 50;
boolean wasMiddleDown = false;
boolean wasJumpDown = false;
boolean showGuide = true;
boolean silent = false;

double aimDirU = 0, aimDirV = 1;
boolean aimValid = false;

double[][] obstacles = new double[6][4];
int obstacleCount = 0;
double[] water = new double[4];
boolean waterOn = false;
double[] sand = new double[4];
boolean sandOn = false;

double[][] aimPath = new double[90][2];
int aimPathCount = 0;
double[][] trail = new double[14][3];
int trailIndex = 0;

String banner = "";
int bannerColor = 0xFFFFFF;
long bannerUntil = 0;

void onLoad() {
    modules.registerSlider("Mode", "", 2, new String[]{"Solo", "Host", "Guest"});
    modules.registerSlider("Spawn Key", "", 0, new String[]{"U", "G", "N", "O", "M"});
    modules.registerSlider("Aim Guide", "", 0, new String[]{"On", "Off"});
}

void onEnable() {
    if (myID == -1) myID = util.randomInt(100000, 999999);
    isSpawned = false;
}

void onDisable() {
    netLeave();
    isSpawned = false;
}

void onKey(String keyName, int keyCode, boolean state, boolean inGui) {
    if (!state || inGui) return;

    String spawnKey = modules.getSliderString(getScriptName(), "Spawn Key");
    if (keyName.equalsIgnoreCase(spawnKey)) {
        if (isSpawned) {
            netLeave();
            isSpawned = false;
            client.print(util.color("&7[&bGOLF&7] &fCourse packed up."));
        } else {
            if (netModeIs("Guest")) netAskHost();
            else spawnCourse();
        }
        return;
    }

    if (gameState == MG_OVER && keyName.equalsIgnoreCase("R")) {
        userRestart();
    }
}

boolean onMouse(int button, boolean state, int mouseX, int mouseY) {
    if (button == -1 && gameState == MG_CHARGE && client.getScreen().equals("")) {
        if (state) {
            chargePower += 4.0;
            if (chargePower > 100.0) chargePower = 100.0;
        } else {
            chargePower -= 4.0;
            if (chargePower < 1.0) chargePower = 1.0;
        }
        return false;
    }
    return true;
}

void spawnCourse() {
    Entity player = client.getPlayer();
    if (player == null) return;

    showGuide = modules.getSliderString(getScriptName(), "Aim Guide").equals("On");

    double yaw = Math.toRadians(render.getRotations()[0]);
    double fx = -Math.sin(yaw);
    double fz = Math.cos(yaw);
    if (Math.abs(fx) > Math.abs(fz)) {
        dirX = fx >= 0 ? 1 : -1;
        dirZ = 0;
    } else {
        dirZ = fz >= 0 ? 1 : -1;
        dirX = 0;
    }
    perpX = dirZ;
    perpZ = -dirX;

    Vec3 pos = player.getPosition();
    double ox = Math.floor(pos.x);
    double oz = Math.floor(pos.z);
    double oy = Math.floor(pos.y);

    if (!checkSpace(ox, oy, oz)) {
        client.print(util.color("&7[&bGOLF&7] &cNot enough flat space for the course."));
        return;
    }

    startX = ox;
    startY = oy;
    startZ = oz;
    isSpawned = true;
    netBeginSpawn();
    resetGame();
    netAfterSpawn(0);

    client.print(util.color("&8&m--------------------------------"));
    client.print(util.color("&b&lMINI GOLF &7- 9 holes"));
    client.print(util.color("&7Aim with the crosshair &fthen middle click to charge"));
    client.print(util.color("&7Scroll &fpower  &8|  &7Jump &fcancel"));
    client.print(util.color("&7Press &b" + modules.getSliderString(getScriptName(), "Spawn Key") + " &7again to pack up."));
}

boolean checkSpace(double ox, double oy, double oz) {
    int samples = 0;
    int badFloor = 0;
    int blockers = 0;

    for (double v = -COURSE_L * 0.5 - 0.4; v <= COURSE_L * 0.5 + 0.4; v += 1.0) {
        for (double u = -COURSE_W * 0.5 - 0.4; u <= COURSE_W * 0.5 + 0.4; u += 1.0) {
            int wx = (int) Math.floor(ox + u * perpX + (COURSE_DIST + v) * dirX);
            int wz = (int) Math.floor(oz + u * perpZ + (COURSE_DIST + v) * dirZ);
            Block floor = world.getBlockAt(wx, (int) Math.floor(oy) - 1, wz);
            samples++;
            if (floor == null || floor.name.contains("air") || floor.name.contains("water") || floor.name.contains("lava")) {
                badFloor++;
            }
            for (double h = 0.2; h <= 1.8; h += 0.5) {
                Block b = world.getBlockAt(wx, (int) Math.floor(oy + h), wz);
                if (b != null && !isSoft(b.name)) blockers++;
            }
        }
    }
    return samples > 0 && badFloor <= samples * 0.15 && blockers <= samples * 0.12;
}

boolean isSoft(String name) {
    if (name == null) return true;
    return name.contains("air") || name.contains("tallgrass") || name.contains("flower")
        || name.contains("snow") || name.contains("carpet");
}

void resetGame() {
    turnMine = netRole != 2;
    resetSheets();
    hole = 1;
    totalStrokes = 0;
    won = false;
    gameState = MG_AIM;
    banner = "";
    bannerUntil = 0;
    setupHole();
}

void setupHole() {
    obstacleCount = 0;
    waterOn = false;
    sandOn = false;
    strokes = 0;
    ballActive = false;
    ballVelU = 0;
    ballVelV = 0;
    ballRoll = 0;
    chargePower = 50;
    smoothCharge = 50;
    aimPathCount = 0;
    for (int i = 0; i < trail.length; i++) trail[i][2] = 0;

    if (hole == 1) {
        holeU = 0; holeV = 5.0;
    } else if (hole == 2) {
        holeU = -2.2; holeV = 5.2;
        addObstacle(1.5, 2.4, 3.2, 2.7);
    } else if (hole == 3) {
        holeU = 2.3; holeV = 5.0;
        sandOn = true; sand[0] = 0.8; sand[1] = 3.4; sand[2] = 3.4; sand[3] = 6.0;
    } else if (hole == 4) {
        holeU = 0; holeV = 5.3;
        waterOn = true; water[0] = -1.3; water[1] = 1.8; water[2] = 1.3; water[3] = 3.6;
    } else if (hole == 5) {
        holeU = -2.3; holeV = 5.4;
        addObstacle(-0.6, 2.3, 0.6, 2.6);
        addObstacle(1.5, 3.8, 3.2, 4.1);
    } else if (hole == 6) {
        holeU = 2.4; holeV = 5.2;
        waterOn = true; water[0] = -2.8; water[1] = 1.6; water[2] = -0.6; water[3] = 3.6;
        addObstacle(0.4, 2.6, 1.8, 2.9);
    } else if (hole == 7) {
        holeU = 0; holeV = 5.8;
        addObstacle(-2.8, 2.4, -1.5, 2.7);
        addObstacle(1.5, 2.4, 2.8, 2.7);
    } else if (hole == 8) {
        holeU = -1.6; holeV = 5.6;
        sandOn = true; sand[0] = -3.0; sand[1] = 3.4; sand[2] = -0.2; sand[3] = 6.0;
        addObstacle(1.0, 2.0, 2.4, 2.3);
    } else {
        holeU = 1.6; holeV = 5.4;
        waterOn = true; water[0] = -1.6; water[1] = 2.4; water[2] = 0.2; water[3] = 4.6;
        addObstacle(-3.2, 1.5, -2.0, 1.8);
    }

    resetBall();
    gameState = MG_AIM;
}

void addObstacle(double u0, double v0, double u1, double v1) {
    if (obstacleCount >= obstacles.length) return;
    obstacles[obstacleCount][0] = u0;
    obstacles[obstacleCount][1] = v0;
    obstacles[obstacleCount][2] = u1;
    obstacles[obstacleCount][3] = v1;
    obstacleCount++;
}

void resetBall() {
    ballU = 0;
    ballV = -6.0;
    ballPrevU = ballU;
    ballPrevV = ballV;
    ballVelU = 0;
    ballVelV = 0;
    ballActive = false;
    lastSafeU = ballU;
    lastSafeV = ballV;
    ballRoll = 0;
}

void onPreUpdate() {
    netFlush();
    netEvents();
    if (!isSpawned) return;
    Entity player = client.getPlayer();
    if (player == null) return;

    boolean guiOpen = !client.getScreen().equals("");
    updateAim(player);

    if (guiOpen && gameState == MG_CHARGE) {
        gameState = MG_AIM;
        chargePower = 50;
        smoothCharge = 50;
    }

    boolean middleDown = keybinds.isMouseDown(2);
    boolean jumpDown = client.isJump();

    if (gameState == MG_CHARGE && !guiOpen) {
        client.setForward(0.0f);
        client.setStrafe(0.0f);
    }

    if (!guiOpen) {
        if (gameState == MG_AIM) {
            if (middleDown && !wasMiddleDown && canAct()) {
                gameState = MG_CHARGE;
                chargePower = 50;
                smoothCharge = 50;
                client.playSound("random.click", 0.5f, 1.4f);
            }
        } else if (gameState == MG_CHARGE) {
            if (middleDown && !wasMiddleDown) {
                putt();
            } else if (jumpDown && !wasJumpDown) {
                gameState = MG_AIM;
                chargePower = 50;
                smoothCharge = 50;
            }
        } else if (gameState == MG_OVER) {
            if (middleDown && !wasMiddleDown) userRestart();
        }
    }

    wasMiddleDown = middleDown;
    wasJumpDown = jumpDown;

    if (gameState == MG_ROLL) stepBall();
    else if (gameState == MG_SINK) {
        pauseTicks--;
        if (pauseTicks <= 0) afterHole();
    }
}

void updateAim(Entity player) {
    double yaw = Math.toRadians(render.getRotations()[0]);
    double fx = -Math.sin(yaw);
    double fz = Math.cos(yaw);
    double au = fx * perpX + fz * perpZ;
    double av = fx * dirX + fz * dirZ;
    double len = Math.sqrt(au * au + av * av);
    if (len > 0.0001) {
        au /= len;
        av /= len;
    } else {
        au = 0;
        av = 1;
    }
    aimDirU = au;
    aimDirV = av;
    aimValid = av > 0.10;
    if (!canAct()) aimValid = false;
    simulatePreview();
}

void putt() {
    if (!aimValid) {
        client.print(util.color("&7[&bGOLF&7] &cAim down the course first."));
        gameState = MG_AIM;
        return;
    }
    if (netRole != 0 && !replaying) netSend("TH", aimDirU + " " + aimDirV + " " + chargePower);
    double speed = 0.38 + 0.62 * (chargePower / 100.0);
    ballVelU = aimDirU * speed;
    ballVelV = aimDirV * speed;
    ballActive = true;
    ballPrevU = ballU;
    ballPrevV = ballV;
    lastSafeU = ballU;
    lastSafeV = ballV;
    strokes++;
    totalStrokes++;
    gameState = MG_ROLL;
    chargePower = 50;
    smoothCharge = 50;
    for (int i = 0; i < trail.length; i++) trail[i][2] = 0;
    if (!silent) client.playSound("random.bow", 0.8f, 1.15f);
}

void stepBall() {
    ballPrevU = ballU;
    ballPrevV = ballV;

    ballU += ballVelU;
    ballV += ballVelV;

    double fr = insideRect(ballU, ballV, sand, sandOn) ? 0.940 : 0.972;
    ballVelU *= fr;
    ballVelV *= fr;

    resolveWalls();
    for (int i = 0; i < obstacleCount; i++) resolveObstacle(obstacles[i]);

    double dx = ballU - holeU;
    double dv = ballV - holeV;
    if (dx * dx + dv * dv < 0.19 * 0.19) {
        sinkBall();
        return;
    }

    if (insideRect(ballU, ballV, water, waterOn)) {
        ballActive = false;
        ballVelU = 0;
        ballVelV = 0;
        strokes++;
        totalStrokes++;
        ballU = lastSafeU;
        ballV = lastSafeV;
        ballPrevU = ballU;
        ballPrevV = ballV;
        gameState = MG_AIM;
        showBanner("water hazard +1", 0x8FBAC4);
        if (!silent) client.playSound("random.fizz", 0.5f, 1.1f);
        return;
    }

    double sp = Math.sqrt(ballVelU * ballVelU + ballVelV * ballVelV);
    ballRoll += sp * 120.0;
    if (ballRoll > 3600.0) ballRoll -= 3600.0;

    trail[trailIndex][0] = ballU;
    trail[trailIndex][1] = ballV;
    trail[trailIndex][2] = 1.0;
    trailIndex = (trailIndex + 1) % trail.length;

    if (sp < 0.008) {
        ballVelU = 0;
        ballVelV = 0;
        ballActive = false;
        gameState = MG_AIM;
    }
}

void resolveWalls() {
    double halfW = COURSE_W * 0.5 - BALL_R;
    double halfL = COURSE_L * 0.5 - BALL_R;
    if (ballU < -halfW) {
        ballU = -halfW;
        ballVelU = Math.abs(ballVelU) * 0.82;
    }
    if (ballU > halfW) {
        ballU = halfW;
        ballVelU = -Math.abs(ballVelU) * 0.82;
    }
    if (ballV < -halfL) {
        ballV = -halfL;
        ballVelV = Math.abs(ballVelV) * 0.82;
    }
    if (ballV > halfL) {
        ballV = halfL;
        ballVelV = -Math.abs(ballVelV) * 0.82;
    }
}

void resolveObstacle(double[] o) {
    double cu = clamp(ballU, o[0], o[2]);
    double cv = clamp(ballV, o[1], o[3]);
    double du = ballU - cu;
    double dv = ballV - cv;
    double d2 = du * du + dv * dv;
    if (d2 >= BALL_R * BALL_R) return;

    if (d2 > 0.000001) {
        double d = Math.sqrt(d2);
        double nu = du / d;
        double nv = dv / d;
        ballU = cu + nu * BALL_R;
        ballV = cv + nv * BALL_R;
        double vn = ballVelU * nu + ballVelV * nv;
        if (vn < 0) {
            ballVelU -= 1.75 * vn * nu;
            ballVelV -= 1.75 * vn * nv;
        }
    } else {
        double dl = ballU - o[0], dr = o[2] - ballU;
        double db = ballV - o[1], dt = o[3] - ballV;
        double m = Math.min(Math.min(dl, dr), Math.min(db, dt));
        if (m == dl) {
            ballU = o[0] - BALL_R;
            if (ballVelU > 0) ballVelU = -ballVelU * 0.78;
        } else if (m == dr) {
            ballU = o[2] + BALL_R;
            if (ballVelU < 0) ballVelU = -ballVelU * 0.78;
        } else if (m == db) {
            ballV = o[1] - BALL_R;
            if (ballVelV > 0) ballVelV = -ballVelV * 0.78;
        } else {
            ballV = o[3] + BALL_R;
            if (ballVelV < 0) ballVelV = -ballVelV * 0.78;
        }
    }
}

boolean insideRect(double u, double v, double[] r, boolean on) {
    return on && u >= r[0] && u <= r[2] && v >= r[1] && v <= r[3];
}

double clamp(double v, double min, double max) {
    if (v < min) return min;
    if (v > max) return max;
    return v;
}

void sinkBall() {
    ballActive = false;
    ballVelU = 0;
    ballVelV = 0;
    ballU = holeU;
    ballV = holeV;
    gameState = MG_SINK;
    pauseTicks = 30;
    showBanner("sunk!", 0xE8D6A8);
    if (!silent) client.playSound("random.orb", 0.9f, 1.25f);
}

void gameOver() {
    gameState = MG_OVER;
    won = totalStrokes <= 36;
    banner = "";
    if (netRole != 0) {
        tallyMatch();
        return;
    }
    if (!silent) {
        client.print(util.color("&7[&bGOLF&7] &f" + (won ? "victory" : "you are loser")));
        if (won) client.playSound("random.levelup", 1.0f, 1.0f);
        else client.playSound("random.pop", 0.8f, 0.7f);
    }
}

void showBanner(String text, int color) {
    banner = text;
    bannerColor = color;
    bannerUntil = silent ? 0 : client.time() + 1800;
}

void simulatePreview() {
    aimPathCount = 0;
    if (!aimValid) return;

    double speed = 0.38 + 0.62 * (chargePower / 100.0);
    double pu = ballU, pv = ballV;
    double vu = aimDirU * speed, vv = aimDirV * speed;
    double halfW = COURSE_W * 0.5 - BALL_R;
    double halfL = COURSE_L * 0.5 - BALL_R;
    boolean wet = false;

    for (int tick = 0; tick < 90; tick++) {
        pu += vu;
        pv += vv;
        vu *= 0.972;
        vv *= 0.972;

        if (pu < -halfW) { pu = -halfW; vu = Math.abs(vu) * 0.82; }
        if (pu > halfW) { pu = halfW; vu = -Math.abs(vu) * 0.82; }
        if (pv < -halfL) { pv = -halfL; vv = Math.abs(vv) * 0.82; }
        if (pv > halfL) { pv = halfL; vv = -Math.abs(vv) * 0.82; }

        for (int i = 0; i < obstacleCount; i++) {
            double[] o = obstacles[i];
            double cu = clamp(pu, o[0], o[2]);
            double cv = clamp(pv, o[1], o[3]);
            double du = pu - cu, dv = pv - cv;
            double d2 = du * du + dv * dv;
            if (d2 < BALL_R * BALL_R && d2 > 0.000001) {
                double d = Math.sqrt(d2);
                double nu = du / d, nv = dv / d;
                pu = cu + nu * BALL_R;
                pv = cv + nv * BALL_R;
                double vn = vu * nu + vv * nv;
                if (vn < 0) {
                    vu -= 1.75 * vn * nu;
                    vv -= 1.75 * vn * nv;
                }
            }
        }

        if (tick % 2 == 0 && aimPathCount < aimPath.length) {
            aimPath[aimPathCount][0] = pu;
            aimPath[aimPathCount][1] = pv;
            aimPathCount++;
        }

        if (insideRect(pu, pv, water, waterOn)) { wet = true; break; }
        double dx = pu - holeU, dv = pv - holeV;
        if (dx * dx + dv * dv < 0.20 * 0.20) break;
        if (Math.sqrt(vu * vu + vv * vv) < 0.01) break;
    }
    previewWet = wet;
}

boolean previewWet = false;

void onRenderWorld(float partialTicks) {
    if (!isSpawned) return;
    if (client.getPlayer() == null) return;

    gl.push();
    gl.enable(3042);
    gl.blend(true);
    gl.enable(2929);
    gl.disable(2884);
    gl.texture2d(false);
    gl.disableItemLighting();

    Vec3 cam = render.getPosition();
    gl.translate(-cam.x, -cam.y, -cam.z);

    drawCourse();
    drawHazards();
    drawObstacles();
    drawHoleAndFlag();
    drawTrail();
    drawPreview();
    drawBall(partialTicks);

    gl.enable(2884);
    gl.texture2d(true);
    gl.enableItemLighting(false);
    gl.pop();
}

double courseWorldX(double u, double v) {
    return startX + dirX * (COURSE_DIST + v) + perpX * u;
}

double courseWorldZ(double u, double v) {
    return startZ + dirZ * (COURSE_DIST + v) + perpZ * u;
}

void drawCourse() {
    double halfW = COURSE_W * 0.5;
    double halfL = COURSE_L * 0.5;

    drawCourseBox(-halfW - 0.35, -halfL - 0.35, halfW + 0.35, halfL + 0.35, 0.02, 0.10, 104, 74, 48, 255);
    drawCourseBox(-halfW, -halfL, halfW, halfL, 0.10, 0.14, 92, 144, 104, 255);

    drawCourseBox(-halfW - 0.28, -halfL - 0.28, -halfW, halfL + 0.28, 0.14, 0.32, 164, 122, 84, 255);
    drawCourseBox(halfW, -halfL - 0.28, halfW + 0.28, halfL + 0.28, 0.14, 0.32, 164, 122, 84, 255);
    drawCourseBox(-halfW - 0.28, -halfL - 0.28, halfW + 0.28, -halfL, 0.14, 0.32, 164, 122, 84, 255);
    drawCourseBox(-halfW - 0.28, halfL, halfW + 0.28, halfL + 0.28, 0.14, 0.32, 164, 122, 84, 255);

    drawCourseBox(-halfW - 0.28, -halfL - 0.28, -halfW, halfL + 0.28, 0.32, 0.022, 226, 212, 184, 255);
    drawCourseBox(halfW, -halfL - 0.28, halfW + 0.28, halfL + 0.28, 0.32, 0.022, 226, 212, 184, 255);
    drawCourseBox(-halfW - 0.28, -halfL - 0.28, halfW + 0.28, -halfL, 0.32, 0.022, 226, 212, 184, 255);
    drawCourseBox(-halfW - 0.28, halfL, halfW + 0.28, halfL + 0.28, 0.32, 0.022, 226, 212, 184, 255);

    drawCourseQuad(-0.65, -6.65, 0.65, -5.35, 0.1455, 214, 198, 168, 255);
    drawCourseCircle(0, -6.0, 0.147, 0.055, 224, 210, 180, 220, 12);

    double[] postU = {-halfW - 0.12, halfW + 0.12};
    double[] postV = {-5.0, -1.7, 1.7, 5.0};
    for (int i = 0; i < postU.length; i++) {
        for (int j = 0; j < postV.length; j++) {
            drawCourseBox(postU[i] - 0.055, postV[j] - 0.055, postU[i] + 0.055, postV[j] + 0.055,
                0.14, 0.56, 154, 112, 76, 255);
            drawCourseCircle(postU[i], postV[j], 0.575, 0.075, 226, 210, 180, 255, 12);
        }
    }
}

void drawCourseBox(double u0, double v0, double u1, double v1, double y0, double y1,
                   int r, int g, int b, int a) {
    double x1 = courseWorldX(u0, v0);
    double z1 = courseWorldZ(u0, v0);
    double x2 = courseWorldX(u1, v1);
    double z2 = courseWorldZ(u1, v1);
    double x = Math.min(x1, x2);
    double z = Math.min(z1, z2);
    double w = Math.abs(x2 - x1);
    double d = Math.abs(z2 - z1);
    if (w < 0.0005 || d < 0.0005 || Math.abs(y1 - y0) < 0.0005) return;
    drawBox3D(x, startY + y0, z, w, y1 - y0, d, r, g, b, a);
}

void drawCourseQuad(double u0, double v0, double u1, double v1, double yOff,
                    int r, int g, int b, int a) {
    double y = startY + yOff;
    gl.color(r, g, b, a);
    gl.begin(7);
    gl.vertex3(courseWorldX(u0, v0), y, courseWorldZ(u0, v0));
    gl.vertex3(courseWorldX(u1, v0), y, courseWorldZ(u1, v0));
    gl.vertex3(courseWorldX(u1, v1), y, courseWorldZ(u1, v1));
    gl.vertex3(courseWorldX(u0, v1), y, courseWorldZ(u0, v1));
    gl.end();
}

void drawCourseCircle(double u, double v, double yOff, double radius,
                      int r, int g, int b, int a, int segments) {
    double cx = courseWorldX(u, v);
    double cz = courseWorldZ(u, v);
    double y = startY + yOff;
    gl.color(r, g, b, a);
    gl.begin(6);
    gl.vertex3(cx, y, cz);
    for (int i = 0; i <= segments; i++) {
        double ang = Math.PI * 2.0 * i / segments;
        gl.vertex3(cx + Math.cos(ang) * radius, y, cz + Math.sin(ang) * radius);
    }
    gl.end();
}

void drawCourseRing(double u, double v, double yOff, double inner, double outer,
                    int r, int g, int b, int a, int segments) {
    double cx = courseWorldX(u, v);
    double cz = courseWorldZ(u, v);
    double y = startY + yOff;
    gl.color(r, g, b, a);
    gl.begin(7);
    for (int i = 0; i < segments; i++) {
        double a0 = Math.PI * 2.0 * i / segments;
        double a1 = Math.PI * 2.0 * (i + 1) / segments;
        double c0 = Math.cos(a0), s0 = Math.sin(a0);
        double c1 = Math.cos(a1), s1 = Math.sin(a1);
        gl.vertex3(cx + c0 * outer, y, cz + s0 * outer);
        gl.vertex3(cx + c1 * outer, y, cz + s1 * outer);
        gl.vertex3(cx + c1 * inner, y, cz + s1 * inner);
        gl.vertex3(cx + c0 * inner, y, cz + s0 * inner);
    }
    gl.end();
}

void drawHazards() {
    if (waterOn) {
        drawCourseBox(water[0] - 0.10, water[1] - 0.10, water[2] + 0.10, water[3] + 0.10,
            0.130, 0.022, 205, 193, 166, 255);
        drawCourseBox(water[0], water[1], water[2], water[3], 0.112, 0.034, 102, 151, 164, 255);
        drawCourseQuad(water[0] + 0.2, water[1] + 0.5, water[2] - 0.4, water[1] + 0.58,
            0.147, 166, 198, 204, 105);
        drawCourseQuad(water[0] + 0.5, water[1] + 1.2, water[2] - 0.2, water[1] + 1.28,
            0.148, 166, 198, 204, 85);
    }
    if (sandOn) {
        drawCourseBox(sand[0] - 0.08, sand[1] - 0.08, sand[2] + 0.08, sand[3] + 0.08,
            0.14, 0.015, 196, 176, 140, 255);
        drawCourseBox(sand[0], sand[1], sand[2], sand[3], 0.14, 0.014, 214, 191, 151, 255);
        drawCourseCircle(sand[0] + 0.5, sand[1] + 0.6, 0.156, 0.045, 226, 207, 170, 160, 10);
        drawCourseCircle(sand[2] - 0.7, sand[3] - 0.5, 0.156, 0.035, 226, 207, 170, 150, 10);
    }
}

void drawObstacles() {
    for (int i = 0; i < obstacleCount; i++) {
        double[] o = obstacles[i];
        drawCourseBox(o[0] - 0.04, o[1] - 0.04, o[2] + 0.04, o[3] + 0.04,
            0.14, 0.30, 132, 95, 64, 255);
        drawCourseBox(o[0], o[1], o[2], o[3], 0.14, 0.30, 174, 130, 88, 255);
        drawCourseBox(o[0] - 0.02, o[1] - 0.02, o[2] + 0.02, o[3] + 0.02,
            0.30, 0.018, 226, 210, 180, 255);
    }
}

void drawHoleAndFlag() {
    drawCourseCircle(holeU, holeV, 0.148, HOLE_R, 15, 24, 22, 255, 24);
    drawCourseRing(holeU, holeV, 0.150, HOLE_R, HOLE_R + 0.025, 226, 214, 188, 245, 24);

    drawCourseBox(holeU - 0.016, holeV - 0.016, holeU + 0.016, holeV + 0.016,
        0.14, 1.48, 224, 212, 188, 255);
    drawCourseCircle(holeU, holeV, 1.49, 0.032, 218, 202, 172, 255, 10);

    double top = startY + 1.50;
    double fx = courseWorldX(holeU, holeV);
    double fz = courseWorldZ(holeU, holeV);
    double tx = courseWorldX(holeU + 0.46, holeV);
    double tz = courseWorldZ(holeU + 0.46, holeV);
    gl.color(190, 105, 86, 240);
    gl.begin(4);
    gl.vertex3(fx, top, fz);
    gl.vertex3(tx, top - 0.06, tz);
    gl.vertex3(tx, top - 0.37, tz);
    gl.end();
}

void drawTrail() {
    for (int i = 0; i < trail.length; i++) {
        if (trail[i][2] <= 0) continue;
        drawCourseCircle(trail[i][0], trail[i][1], 0.151, 0.035,
            226, 218, 198, (int)(trail[i][2] * 70), 10);
    }
}

void drawPreview() {
    if (!showGuide || (gameState != MG_AIM && gameState != MG_CHARGE)) return;
    if (!aimValid || aimPathCount < 1) return;

    gl.depthMask(false);
    for (int i = 0; i < aimPathCount; i++) {
        double fade = 1.0 - (double)i / (aimPathCount + 4.0);
        int a = (int)(150 * fade);
        int cr = previewWet ? 118 : 244;
        int cg = previewWet ? 164 : 230;
        int cb = previewWet ? 178 : 196;
        drawCourseCircle(aimPath[i][0], aimPath[i][1], 0.155, 0.026, cr, cg, cb, a, 8);
    }

    double lastU = aimPath[aimPathCount - 1][0];
    double lastV = aimPath[aimPathCount - 1][1];
    int cr = previewWet ? 118 : 244;
    int cg = previewWet ? 164 : 226;
    int cb = previewWet ? 178 : 184;
    drawCourseRing(lastU, lastV, 0.158, 0.075, 0.105, cr, cg, cb, 220, 20);
    drawCourseCircle(lastU, lastV, 0.159, 0.022, 246, 238, 214, 220, 10);
    gl.depthMask(true);
}

void drawBall(float partialTicks) {
    if (gameState == MG_SINK) return;
    double u = ballPrevU + (ballU - ballPrevU) * partialTicks;
    double v = ballPrevV + (ballV - ballPrevV) * partialTicks;
    double wx = courseWorldX(u, v);
    double wz = courseWorldZ(u, v);
    double wy = startY + GREEN_Y + BALL_R;

    drawCourseCircle(u, v, GREEN_Y + 0.006, 0.155, 22, 42, 28, 80, 14);
    drawBallSphere(wx, wy, wz, BALL_R);
}

void drawBallSphere(double cx, double cy, double cz, double radius) {
    int stacks = 8;
    int slices = 10;
    double lx = -0.45, ly = 0.82, lz = 0.35;
    double ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
    lx /= ll; ly /= ll; lz /= ll;

    gl.begin(7);
    for (int i = 0; i < stacks; i++) {
        double lat0 = Math.PI * (-0.5 + (double)i / stacks);
        double lat1 = Math.PI * (-0.5 + (double)(i + 1) / stacks);
        double y0 = Math.sin(lat0);
        double r0 = Math.cos(lat0);
        double y1 = Math.sin(lat1);
        double r1 = Math.cos(lat1);
        for (int j = 0; j < slices; j++) {
            double lon0 = Math.PI * 2.0 * j / slices;
            double lon1 = Math.PI * 2.0 * (j + 1) / slices;
            ballVertex(cx, cy, cz, radius, r0, y0, lon0, lx, ly, lz);
            ballVertex(cx, cy, cz, radius, r0, y0, lon1, lx, ly, lz);
            ballVertex(cx, cy, cz, radius, r1, y1, lon1, lx, ly, lz);
            ballVertex(cx, cy, cz, radius, r1, y1, lon0, lx, ly, lz);
        }
    }
    gl.end();
}

void ballVertex(double cx, double cy, double cz, double radius,
                double rr, double yy, double lon, double lx, double ly, double lz) {
    double nx = rr * Math.cos(lon);
    double nz = rr * Math.sin(lon);
    double d = nx * lx + yy * ly + nz * lz;
    double sh = 0.58 + 0.42 * Math.max(0.0, d);
    double spec = Math.pow(Math.max(0.0, d), 18.0) * 0.35;
    int r = clamp255(238 * sh + 255 * spec);
    int g = clamp255(234 * sh + 250 * spec);
    int b = clamp255(222 * sh + 235 * spec);
    gl.color(r, g, b, 255);
    gl.vertex3(cx + nx * radius, cy + yy * radius, cz + nz * radius);
}

void drawBox3D(double x, double y, double z, double w, double h, double d,
               int r, int g, int b, int a) {
    gl.color(clamp255(r * 0.72), clamp255(g * 0.72), clamp255(b * 0.72), a);
    gl.begin(7);
    gl.vertex3(x, y, z);
    gl.vertex3(x + w, y, z);
    gl.vertex3(x + w, y, z + d);
    gl.vertex3(x, y, z + d);
    gl.end();

    gl.color(r, g, b, a);
    gl.begin(7);
    gl.vertex3(x, y + h, z);
    gl.vertex3(x, y + h, z + d);
    gl.vertex3(x + w, y + h, z + d);
    gl.vertex3(x + w, y + h, z);
    gl.end();

    gl.color(clamp255(r * 0.86), clamp255(g * 0.86), clamp255(b * 0.86), a);
    gl.begin(7);
    gl.vertex3(x, y, z);
    gl.vertex3(x, y + h, z);
    gl.vertex3(x + w, y + h, z);
    gl.vertex3(x + w, y, z);
    gl.end();
    gl.begin(7);
    gl.vertex3(x, y, z + d);
    gl.vertex3(x + w, y, z + d);
    gl.vertex3(x + w, y + h, z + d);
    gl.vertex3(x, y + h, z + d);
    gl.end();

    gl.color(clamp255(r * 0.78), clamp255(g * 0.78), clamp255(b * 0.78), a);
    gl.begin(7);
    gl.vertex3(x, y, z);
    gl.vertex3(x, y, z + d);
    gl.vertex3(x, y + h, z + d);
    gl.vertex3(x, y + h, z);
    gl.end();
    gl.begin(7);
    gl.vertex3(x + w, y, z);
    gl.vertex3(x + w, y + h, z);
    gl.vertex3(x + w, y + h, z + d);
    gl.vertex3(x + w, y, z + d);
    gl.end();
}

int clamp255(double v) {
    if (v < 0) return 0;
    if (v > 255) return 255;
    return (int)v;
}

void onRenderTick(float partialTicks) {
    if (!isSpawned) return;
    netPanel();
    if (!client.getScreen().equals("")) return;

    int[] display = client.getDisplaySize();
    float sx = display[0] / 2.0f;
    float sy = display[1] / 2.0f;
    if (netRole != 0 && !turnMine && gameState == MG_AIM) {
        drawCenteredText(turnText(), sx, sy + 24.0f, 0.95f, 0x7FE7FF);
        return;
    }
    if (netRole != 0 && peerID == -1) {
        drawCenteredText(turnText(), sx, sy + 24.0f, 0.95f, 0x7FE7FF);
        return;
    }

    if (gameState == MG_OVER) {
        drawResult(sx, sy);
        return;
    }

    if (client.time() < bannerUntil && !banner.equals("")) {
        drawBanner(sx, sy);
    }

    if (gameState == MG_SINK) {
        drawCenteredText("sunk!", sx, sy + 22.0f, 1.0f, 0xF0DFAE);
        return;
    }

    drawCenteredText("hole " + hole + " / 9   stroke " + strokes,
        sx, sy + 18.0f, 0.56f, 0xC8C0AA);

    if (gameState == MG_AIM) {
        drawCenteredText("middle click to putt", sx, sy + 36.0f, 0.90f, 0xFFFFFF);
        drawCenteredText("look at the green  |  scroll power", sx, sy + 53.0f, 0.58f, 0xAAAAAA);
        if (!aimValid) {
            drawCenteredText("look down the course", sx, sy + 68.0f, 0.62f, 0xFF7777);
        }
    } else if (gameState == MG_CHARGE) {
        drawPowerBar(sx, sy);
    } else if (gameState == MG_ROLL) {
        drawCenteredText("rolling...", sx, sy + 34.0f, 0.82f, 0xE8E0CC);
    }
}

void drawPowerBar(float sx, float sy) {
    smoothCharge += (chargePower - smoothCharge) * 0.22;
    float w = 132.0f;
    float h = 7.0f;
    float x = sx - w * 0.5f;
    float y = sy + 26.0f;

    render.roundedRect(x - 4.0f, y - 4.0f, x + w + 4.0f, y + h + 4.0f, 6.0f, 0x77000000);
    render.roundedRect(x - 1.0f, y - 1.0f, x + w + 1.0f, y + h + 1.0f, 4.0f, 0xFF05080D);
    render.rect(x, y, x + w, y + h, 0xFF3C403A);
    float fill = (float)(smoothCharge / 100.0) * w;
    if (fill > 2.0f) render.roundedRect(x, y, x + fill, y + h, 3.0f, 0xFFD7BC7A);
    for (int i = 1; i <= 4; i++) {
        float tickX = x + w * (i * 0.2f);
        render.rect(tickX, y + 1.0f, tickX + 1.0f, y + h - 1.0f, 0x55FFFFFF);
    }
    drawCenteredText((int)chargePower + "%", sx, y + h + 5.0f, 0.62f, 0xFFFFFF);
    drawCenteredText("middle click to putt", sx, sy + 56.0f, 0.86f, 0xFFFFDD);
    drawCenteredText("scroll power  |  jump to cancel", sx, sy + 72.0f, 0.56f, 0xAAAAAA);
}

void drawBanner(float sx, float sy) {
    float scale = 1.8f;
    float tw = render.getFontWidth(banner) * scale;
    float top = sy - 92.0f;
    if (top < 64.0f) top = 64.0f;
    render.text(banner, sx - tw * 0.5f, top, scale, bannerColor, true);
}

void drawResult(float sx, float sy) {
    if (netRole != 0) {
        int mine = turnMine ? totalStrokes : otherTotal, theirs = turnMine ? otherTotal : totalStrokes;
        drawCenteredText(mine == theirs ? "draw" : (mine < theirs ? "victory" : "you are loser"), sx, sy - 22.0f, 2.8f, 0xFFD166);
        drawCenteredText("you " + mine + "  |  " + peerName + " " + theirs, sx, sy + 14.0f, 0.9f, 0xFFFFFF);
        drawCenteredText("middle click to play again", sx, sy + 36.0f, 0.68f, 0xCCCCCC);
        return;
    }
    String text = won ? "victory" : "you are loser";
    int color = won ? 0x8FDF9A : 0xE08A7A;
    drawCenteredText(text, sx, sy - 22.0f, 2.8f, color);
    drawCenteredText("middle click to play again", sx, sy + 36.0f, 0.68f, 0xCCCCCC);
    drawCenteredText("U to pack up", sx, sy + 50.0f, 0.52f, 0x888888);
}

void drawCenteredText(String text, float x, float y, float scale, int color) {
    if (text == null || text.equals("")) return;
    float w = render.getFontWidth(text) * scale;
    render.text(text, x - w * 0.5f, y, scale, color, true);
}

// ---------------------------------------------------------------- multiplayer (party chat)

int myID = -1, peerID = -1;
int netRole = 0;              // 0 = local, 1 = host, 2 = guest
String peerName = "Guest";
ArrayList<String> netQueue = new ArrayList<>();
long netLastSend = 0;
double netSize = 0;
String statPeer = "";
int netRound = 0, pendingRound = 0;

boolean netModeIs(String mode) {
    return modules.getSliderString(getScriptName(), "Mode").equals(mode);
}

void netBeginSpawn() {
    netRole = netModeIs("Host") ? 1 : 0;
    peerID = -1;
    peerName = "Guest";
    netQueue.clear();
    netRound = 0;
    pendingRound = 0;
    netNewSession();
}

void netAfterSpawn(double size) {
    netSize = size;
    if (netRole == 1) netSend("SP", startX + " " + startY + " " + startZ + " " + dirX + " " + dirZ
        + " " + size + " " + client.getUser());
}

// The trailing number keeps Hypixel from rejecting a repeated message.
void netSend(String cmd, String args) {
    if (netRole == 0) return;
    netQueue.add("/pc !GLF " + cmd + " " + myID + " " + args + " " + (client.time() % 100000L));
}

void netFlush() {
    if (netQueue.isEmpty() || client.time() - netLastSend < 1000L) return;
    netLastSend = client.time();
    client.chat(netQueue.remove(0));
}

void netLeave() {
    netQueue.clear();
    if (netRole != 0 && isSpawned) client.chat("/pc !GLF RM " + myID + " " + (client.time() % 100000L));
    netRole = 0;
    peerID = -1;
}

void netMsg(String text) {
    client.print(util.color("&7[&bGOLF&7] &f" + text));
}

// The command is located by its tag, so any party chat format works.
boolean onChat(String message, int type) {
    String clean = util.strip(message);
    int at = clean.indexOf("!GLF ");
    if (at < 0 || !(netModeIs("Host") || netModeIs("Guest"))) return true;
    try {
        String[] a = clean.substring(at).trim().split(" ");
        String cmd = a[1];
        int id = Integer.parseInt(a[2]);
        if (id == myID) return false;

        if (cmd.equals("HI")) {
            if (netRole == 1 && isSpawned && peerID == -1) netAfterSpawn(netSize);
        } else if (cmd.equals("SP")) {
            if (!netModeIs("Guest")) return false;
            startX = Double.parseDouble(a[3]);
            startY = Double.parseDouble(a[4]);
            startZ = Double.parseDouble(a[5]);
            dirX = Double.parseDouble(a[6]);
            dirZ = Double.parseDouble(a[7]);
            perpX = dirZ;
            perpZ = -dirX;
            netQueue.clear();
            netRole = 2;
            peerID = id;
            peerName = a[9];
            isSpawned = true;
            netRound = 0;
            pendingRound = 0;
            netNewSession();
            statsFor(peerName);
            netStart(Double.parseDouble(a[8]));
            netSend("JN", id + " " + client.getUser());
            netMsg("Joined " + peerName + "'s game.");
        } else if (cmd.equals("JN")) {
            if (netRole == 1 && peerID == -1 && Integer.parseInt(a[3]) == myID) {
                peerID = id;
                peerName = a[4];
                statsFor(peerName);
                netMsg(peerName + " joined your game!");
            }
        } else if (id == peerID) {
            if (cmd.equals("RM")) {
                netMsg(peerName + " left the game.");
                isSpawned = false;
                netRole = 0;
                peerID = -1;
            } else {
                netData(cmd, a);
            }
        }
    } catch (Exception e) {
        return true;
    }
    return false;
}

// Guest pressing the spawn key asks a host who spawned earlier to resend.
void netAskHost() {
    netMsg("Looking for the host's game...");
    client.chat("/pc !GLF HI " + myID + " " + (client.time() % 100000L));
}

void netRestart() {
    netRound++;
    netSend("RS", "" + netRound);
}

void statsFor(String name) {
    if (!name.equals(statPeer)) {
        statPeer = name;
        resetStats();
    }
}

void drawPanel(String title, String nameA, String valueA, String nameB, String valueB, float y1) {
    int[] display = client.getDisplaySize();
    float rowH = render.getFontHeight() + 3;
    float x2 = display[0] - 6, x1 = x2 - 104;
    render.roundedRect(x1, y1, x2, y1 + rowH * 3 + 6, 4f, 0xB0111111);
    render.text(util.color("&6&l" + title), x1 + 6, y1 + 5, 1.0f, 0xFFFFAA00, true);
    drawPanelRow(x1, x2, y1 + 5 + rowH, "&e", nameA, valueA);
    drawPanelRow(x1, x2, y1 + 5 + rowH * 2, "&7", nameB, valueB);
}

void drawPanelRow(float x1, float x2, float y, String colour, String name, String value) {
    if (name.length() > 12) name = name.substring(0, 12);
    render.text(util.color(colour + name), x1 + 6, y, 1.0f, 0xFFFFFFFF, true);
    render.text(util.color("&f" + value), x2 - 6 - render.getFontWidth(value), y, 1.0f, 0xFFFFFFFF, true);
}

boolean turnMine = true;
boolean replaying = false;
ArrayList<String[]> netShots = new ArrayList<>();

boolean canAct() {
    return netRole == 0 || (turnMine && peerID != -1);
}

String turnText() {
    if (peerID == -1) return "waiting for an opponent...";
    return peerName + "'s turn";
}

void userRestart() {
    if (netRole != 0) netRestart();
    resetGame();
}

void netNewSession() {
    netShots.clear();
}

// Remote actions are applied in order, once our copy has caught up.
void netEvents() {
    if (netRole == 0 || !isSpawned) return;
    if (pendingRound > netRound && gameState == MG_OVER) {
        netRound = pendingRound;
        resetGame();
    }
    if (!turnMine && gameState == MG_AIM && !netShots.isEmpty()) replay(netShots.remove(0));
}

void netData(String cmd, String[] a) {
    if (cmd.equals("TH")) netShots.add(a);
    else if (cmd.equals("RS")) pendingRound = Integer.parseInt(a[3]);
}

int otherTotal = 0;
int myMatches = 0, oppMatches = 0;

void resetSheets() {
    otherTotal = 0;
}

void resetStats() {
    myMatches = 0;
    oppMatches = 0;
}

void netStart(double size) {
    showGuide = modules.getSliderString(getScriptName(), "Aim Guide").equals("On");
    resetGame();
}

void replay(String[] a) {
    aimDirU = Double.parseDouble(a[3]);
    aimDirV = Double.parseDouble(a[4]);
    chargePower = Double.parseDouble(a[5]);
    aimValid = true;
    replaying = true;
    putt();
    replaying = false;
}

// Host plays the hole first, then the guest plays the same hole.
void afterHole() {
    if (netRole != 0) {
        boolean secondPlayer = turnMine == (netRole == 2);
        turnMine = !turnMine;
        int t = totalStrokes;
        totalStrokes = otherTotal;
        otherTotal = t;
        if (!secondPlayer) {
            setupHole();
            return;
        }
    }
    hole++;
    if (hole > 9) {
        if (netRole != 0) {
            // Keep the guest's total active on both clients for the result screen.
            turnMine = netRole == 2;
            int t = totalStrokes;
            totalStrokes = otherTotal;
            otherTotal = t;
        }
        gameOver();
    } else setupHole();
}

void tallyMatch() {
    int mine = turnMine ? totalStrokes : otherTotal, theirs = turnMine ? otherTotal : totalStrokes;
    if (mine < theirs) myMatches++;
    else if (theirs < mine) oppMatches++;
}

void netPanel() {
    int mine = turnMine ? totalStrokes : otherTotal, theirs = turnMine ? otherTotal : totalStrokes;
    if (netRole == 0) drawPanel("MINI GOLF", client.getUser(), "" + totalStrokes, "Hole", "" + hole, 34f);
    else drawPanel("GOLF " + myMatches + ":" + oppMatches, client.getUser(), "" + mine, peerName, "" + theirs, 34f);
}
