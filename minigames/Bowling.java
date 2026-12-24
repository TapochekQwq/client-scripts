// Bowling - a Raven B4 script minigame
// Press the spawn key (B by default) while looking at a flat, open area.
// Middle click to charge, scroll to change power, hold A/D to add curve,
// middle click again to throw. Jump cancels a charge.

double startX = 0, startY = 0, startZ = 0;
boolean isSpawned = false;

double laneW = 2.70;
double laneLen = 20.0;
double laneY = 0.08;
double gutterW = 0.46;
double ballR = 0.20;
double pinR = 0.135;

double dirX = 0, dirZ = 1;
double perpX = 1, perpZ = 0;

double ballU = 0, ballV = 0.90;
double ballPrevU = 0, ballPrevV = 0.90;
double ballVelU = 0, ballVelV = 0;
double ballDrop = 0, ballDropPrev = 0;
double ballSpin = 0;
double ballRot = 0;
boolean ballInGutter = false;
boolean ballActive = false;

double[][] pins = new double[10][16];
double[][] confetti;
double[][] trail = new double[18][4];
int trailIndex = 0;

final int ST_AIM = 0;
final int ST_CHARGE = 1;
final int ST_ROLL = 2;
final int ST_PAUSE = 3;
final int ST_OVER = 4;

int gameState = ST_AIM;
int frame = 0;
int ballNo = 0;
int[][] frameRolls = new int[10][3];
int[] frameCount = new int[10];
int pinsAtStart = 10;
int strikeCount = 0;
int spareCount = 0;

double chargePower = 50;
double smoothCharge = 50;
boolean wasMiddleDown = false;
boolean wasJumpDown = false;

int rollTicks = 0;
int settleTicks = 0;
int pauseTicks = 0;
int lastPinSound = -99;
int lastGutterSound = -99;

String banner = "";
int bannerColor = 0xFFFFFF;
long bannerUntil = 0;

boolean showGuide = true;
int[] ballRGB = new int[]{35, 105, 220};

void onLoad() {
    modules.registerSlider("Mode", "", 2, new String[]{"Solo", "Host", "Guest"});
    modules.registerSlider("Spawn Key", "", 0, new String[]{"U", "B", "N", "G"});
    modules.registerSlider("Lane Length", " blocks", 20.0, 14.0, 28.0, 1.0);
    modules.registerSlider("Ball Style", "", 0, new String[]{"Ocean", "Lava", "Toxic", "Galaxy", "Classic"});
    modules.registerSlider("Aim Guide", "", 0, new String[]{"On", "Off"});
}

void onEnable() {
    if (myID == -1) myID = util.randomInt(100000, 999999);
    isSpawned = false;
    ballActive = false;
    confetti = null;
}

void onDisable() {
    netLeave();
    isSpawned = false;
    ballActive = false;
    confetti = null;
}

void onKey(String keyName, int keyCode, boolean state, boolean inGui) {
    if (!state || inGui) return;

    String spawnKey = modules.getSliderString(getScriptName(), "Spawn Key");
    if (keyName.equalsIgnoreCase(spawnKey)) {
        if (isSpawned) {
            netLeave();
            isSpawned = false;
            ballActive = false;
            confetti = null;
            client.print(util.color("&7[&bBOWL&7] &fLane packed up."));
        } else {
            if (netModeIs("Guest")) netAskHost();
            else spawnLane();
        }
        return;
    }

    if (gameState == ST_OVER && keyName.equalsIgnoreCase("R")) {
        userRestart();
    }
}

boolean onMouse(int button, boolean state, int mouseX, int mouseY) {
    if (button == -1 && gameState == ST_CHARGE && client.getScreen().equals("")) {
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

void spawnLane() {
    Entity player = client.getPlayer();
    if (player == null) return;

    laneLen = modules.getSlider(getScriptName(), "Lane Length");
    showGuide = modules.getSliderString(getScriptName(), "Aim Guide").equals("On");
    applyBallStyle();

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
    double ox = Math.floor(pos.x) + dirX * 3.0;
    double oz = Math.floor(pos.z) + dirZ * 3.0;
    double oy = Math.floor(pos.y);

    if (!checkSpace(ox, oy, oz)) {
        client.print(util.color("&7[&bBOWL&7] &cNot enough flat space for a lane."));
        client.print(util.color("&7[&bBOWL&7] &7Look at open flat ground and try again."));
        return;
    }

    startX = ox;
    startY = oy;
    startZ = oz;
    isSpawned = true;
    netBeginSpawn();
    resetGame();
    netAfterSpawn(laneLen);

    client.print(util.color("&8&m--------------------------------"));
    client.print(util.color("&b&lBOWLING &7- 10 frames"));
    client.print(util.color("&7Middle click &fto charge  &8|  &7Scroll &fpower"));
    client.print(util.color("&7Hold &bA/D &7while charging to curve the ball"));
    client.print(util.color("&7Middle click again &fto throw  &8|  &7Jump &fcancel"));
    client.print(util.color("&7Press &b" + modules.getSliderString(getScriptName(), "Spawn Key") + " &7again to pack up."));
}

boolean checkSpace(double ox, double oy, double oz) {
    int samples = 0;
    int badFloor = 0;
    int obstacles = 0;

    for (double v = -3.4; v <= laneLen + 0.4; v += 2.0) {
        for (int c = -2; c <= 2; c++) {
            double u = c * (laneW * 0.25 + gutterW * 0.25);
            int wx = (int)Math.floor(ox + u * perpX + v * dirX);
            int wz = (int)Math.floor(oz + u * perpZ + v * dirZ);

            Block floor = world.getBlockAt(wx, (int)Math.floor(oy) - 1, wz);
            samples++;
            if (floor == null || floor.name.contains("air") || floor.name.contains("water") || floor.name.contains("lava")) {
                badFloor++;
            }

            for (int h = 0; h < 3; h++) {
                Block b = world.getBlockAt(wx, (int)Math.floor(oy) + h, wz);
                if (b != null && !isSoftBlock(b.name)) obstacles++;
            }
        }
    }

    return samples > 0 && badFloor <= samples * 0.25 && obstacles <= 2;
}

boolean isSoftBlock(String name) {
    if (name == null) return true;
    return name.contains("air") || name.contains("tallgrass") || name.contains("flower")
        || name.contains("snow") || name.contains("carpet");
}

void applyBallStyle() {
    String style = modules.getSliderString(getScriptName(), "Ball Style");
    if (style.equals("Lava")) {
        ballRGB = new int[]{220, 70, 32};
    } else if (style.equals("Toxic")) {
        ballRGB = new int[]{120, 225, 55};
    } else if (style.equals("Galaxy")) {
        ballRGB = new int[]{125, 65, 220};
    } else if (style.equals("Classic")) {
        ballRGB = new int[]{26, 28, 34};
    } else {
        ballRGB = new int[]{35, 105, 220};
    }
}

void resetGame() {
    turnMine = netRole != 2;
    resetSheets();
    frame = 0;
    ballNo = 0;
    frameRolls = new int[10][3];
    frameCount = new int[10];
    strikeCount = 0;
    spareCount = 0;
    gameState = ST_AIM;
    banner = "";
    bannerUntil = 0;
    confetti = null;
    applyBallStyle();
    resetPins();
    resetBall();
}

void resetBall() {
    ballU = 0;
    ballV = 0.90;
    ballPrevU = ballU;
    ballPrevV = ballV;
    ballVelU = 0;
    ballVelV = 0;
    ballDrop = 0;
    ballDropPrev = 0;
    ballSpin = 0;
    ballRot = 0;
    ballInGutter = false;
    ballActive = false;
    rollTicks = 0;
    settleTicks = 0;
    chargePower = 50;
    smoothCharge = 50;
    for (int i = 0; i < trail.length; i++) trail[i][2] = 0;
}

void resetPins() {
    double apexV = laneLen - 2.75;
    double spacingU = 0.58;
    double spacingV = 0.50;
    int idx = 0;

    for (int row = 0; row < 4; row++) {
        for (int col = 0; col <= row; col++) {
            double u = (col - row * 0.5) * spacingU;
            double v = apexV + row * spacingV;
            pins[idx][0] = u;
            pins[idx][1] = v;
            pins[idx][2] = 0;
            pins[idx][3] = 0;
            pins[idx][4] = 1;
            pins[idx][5] = 1;
            pins[idx][6] = 0;
            pins[idx][7] = 0;
            pins[idx][8] = 1;
            pins[idx][9] = u;
            pins[idx][10] = v;
            pins[idx][11] = u;
            pins[idx][12] = v;
            pins[idx][13] = 0;
            pins[idx][14] = 0;
            pins[idx][15] = idx + 1;
            idx++;
        }
    }
}

void clearDeadwood() {
    for (int i = 0; i < pins.length; i++) {
        if (pins[i][4] == 0) pins[i][5] = 0;
        else pins[i][6] = 0;
    }
}

int countStanding() {
    int n = 0;
    for (int i = 0; i < pins.length; i++) {
        if (pins[i][5] == 1 && pins[i][4] == 1) n++;
    }
    return n;
}

void onPreUpdate() {
    netFlush();
    netEvents();
    if (!isSpawned) return;
    Entity player = client.getPlayer();
    if (player == null) return;

    boolean guiOpen = !client.getScreen().equals("");
    updateAim();

    if (guiOpen && gameState == ST_CHARGE) {
        gameState = ST_AIM;
        ballSpin = 0;
        chargePower = 50;
        smoothCharge = 50;
    }

    boolean middleDown = keybinds.isMouseDown(2);
    boolean jumpDown = client.isJump();

    if (gameState == ST_CHARGE && !guiOpen) {
        client.setForward(0.0f);
        client.setStrafe(0.0f);
        if (keybinds.isKeyDown(30)) ballSpin -= 0.025;
        if (keybinds.isKeyDown(32)) ballSpin += 0.025;
        if (ballSpin < -1.0) ballSpin = -1.0;
        if (ballSpin > 1.0) ballSpin = 1.0;
    }

    if (!guiOpen) {
        if (gameState == ST_AIM) {
            if (middleDown && !wasMiddleDown && canAct()) {
                gameState = ST_CHARGE;
                chargePower = 50;
                smoothCharge = 50;
                ballSpin = 0;
                client.playSound("random.click", 0.5f, 1.4f);
            }
        } else if (gameState == ST_CHARGE) {
            if (middleDown && !wasMiddleDown) {
                throwBall();
            } else if (jumpDown && !wasJumpDown) {
                gameState = ST_AIM;
                ballSpin = 0;
                chargePower = 50;
                smoothCharge = 50;
            }
        } else if (gameState == ST_OVER) {
            if (middleDown && !wasMiddleDown) {
                userRestart();
                client.playSound("random.click", 0.6f, 1.2f);
            }
        }
    }

    wasMiddleDown = middleDown;
    wasJumpDown = jumpDown;

    simulate();
}

void updateAim() {
    double yaw = Math.toRadians(render.getRotations()[0]);
    double ax = -Math.sin(yaw);
    double az = Math.cos(yaw);
    double au = ax * perpX + az * perpZ;
    double av = ax * dirX + az * dirZ;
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
    aimValid = av > 0.15;
}

double aimDirU = 0;
double aimDirV = 1;
boolean aimValid = true;
double[] aimPathU = new double[128];
double[] aimPathV = new double[128];

void throwBall() {
    if (!replaying) updateAim();
    if (!aimValid) {
        client.print(util.color("&7[&bBOWL&7] &cTurn toward the pins first."));
        client.playSound("random.fizz", 0.4f, 1.5f);
        return;
    }

    if (!replaying) shotSeed = util.randomInt(1, 999999);
    if (netRole != 0 && !replaying) netSend("TH", aimDirU + " " + aimDirV + " " + chargePower + " " + ballSpin + " " + shotSeed);
    double speed = 0.34 + 0.58 * (chargePower / 100.0);
    ballVelU = aimDirU * speed;
    ballVelV = aimDirV * speed;
    ballActive = true;
    ballInGutter = false;
    ballDrop = 0;
    ballDropPrev = 0;
    pinsAtStart = countStanding();
    rollTicks = 0;
    settleTicks = 0;
    lastPinSound = -99;
    lastGutterSound = -99;
    gameState = ST_ROLL;
    for (int i = 0; i < trail.length; i++) trail[i][2] = 0;
    client.playSound("random.bow", 1.0f, 0.75f);
}

void simulate() {
    ballPrevU = ballU;
    ballPrevV = ballV;
    ballDropPrev = ballDrop;

    for (int i = 0; i < pins.length; i++) {
        pins[i][11] = pins[i][0];
        pins[i][12] = pins[i][1];
        pins[i][13] = pins[i][6];
        if (pins[i][14] > 0) pins[i][14] -= 0.06;
    }

    if (gameState == ST_ROLL) {
        rollTicks++;

        if (ballActive) {
            if (!ballInGutter) {
                ballVelU += ballSpin * 0.0018 * (Math.abs(ballVelV) / 0.8 + 0.2);
            }

            int steps = 4;
            for (int s = 0; s < steps; s++) {
                if (ballActive) {
                    ballU += ballVelU / steps;
                    ballV += ballVelV / steps;
                    checkGutter();
                    if (!ballInGutter) resolveBallPins();
                }
                movePins(1.0 / steps);
                resolvePinPins();
            }

            double fr = ballInGutter ? 0.981 : 0.9775;
            ballVelU *= fr;
            ballVelV *= fr;

            double sp = Math.sqrt(ballVelU * ballVelU + ballVelV * ballVelV);
            ballRot += (sp / ballR) * (180.0 / Math.PI) * 0.22;
            if (ballRot > 3600.0) ballRot -= 3600.0;

            if (ballV > laneLen - 0.42) {
                ballV = laneLen - 0.42;
                ballVelV *= -0.12;
                ballVelU *= 0.5;
            }
            if (ballV < 0.25) {
                ballV = 0.25;
                ballVelV = Math.abs(ballVelV) * 0.2;
            }

            if (sp < 0.012) {
                ballVelU = 0;
                ballVelV = 0;
                ballActive = false;
            }
            ballDrop += ((ballInGutter ? 0.045 : 0.0) - ballDrop) * 0.25;
        }

        updatePinFall();
        updateTrail();

        boolean stable = !ballActive
            || (Math.abs(ballVelU) < 0.02 && Math.abs(ballVelV) < 0.02);
        for (int i = 0; i < pins.length; i++) {
            if (pins[i][5] == 1 && Math.abs(pins[i][2]) + Math.abs(pins[i][3]) > 0.05) {
                stable = false;
            }
        }

        if (stable && rollTicks > 35) settleTicks++;
        else settleTicks = 0;

        if (settleTicks > 12) finalizeRoll();
    } else if (gameState == ST_PAUSE) {
        updatePinFall();
        updateTrail();
        pauseTicks--;
        if (pauseTicks <= 0) afterRoll();
    }

    updateConfetti();
}

void checkGutter() {
    double limit = laneW * 0.5 - 0.06;
    if (!ballInGutter && Math.abs(ballU) > limit) {
        ballInGutter = true;
        ballU = (ballU >= 0 ? 1 : -1) * (laneW * 0.5 + gutterW * 0.5);
        ballVelU = 0;
        if (rollTicks - lastGutterSound > 8) {
            client.playSound("random.fizz", 0.35f, 1.6f);
            lastGutterSound = rollTicks;
        }
    }
    if (ballInGutter) {
        ballU = (ballU >= 0 ? 1 : -1) * (laneW * 0.5 + gutterW * 0.5);
        ballVelU = 0;
    }
}

void resolveBallPins() {
    for (int i = 0; i < pins.length; i++) {
        if (pins[i][5] == 0) continue;
        boolean standing = pins[i][4] == 1;
        double sum = ballR + (standing ? pinR : pinR * 0.55);
        double du = pins[i][0] - ballU;
        double dv = pins[i][1] - ballV;
        double d2 = du * du + dv * dv;
        if (d2 >= sum * sum || d2 < 0.000001) continue;

        double d = Math.sqrt(d2);
        double nu = du / d;
        double nv = dv / d;
        double overlap = sum - d;

        ballU -= nu * overlap * 0.22;
        ballV -= nv * overlap * 0.22;
        pins[i][0] += nu * overlap * 0.78;
        pins[i][1] += nv * overlap * 0.78;

        double rel = (ballVelU - pins[i][2]) * nu + (ballVelV - pins[i][3]) * nv;
        if (rel > 0) {
            pins[i][2] += rel * nu * 0.85 + (pinNoise() - 0.5) * 0.13;
            pins[i][3] += rel * nv * 0.85 + rel * 0.16 + (pinNoise() - 0.5) * 0.09;
            double ballDrag = standing ? 0.20 : 0.08;
            ballVelU -= rel * nu * ballDrag;
            ballVelV -= rel * nv * ballDrag;

            if (pins[i][4] == 1) {
                pinKnock(i, pins[i][2], pins[i][3]);
            }
            playPinSound(rel);
        }
    }
}

void movePins(double dt) {
    double halfPlay = laneW * 0.5 - 0.04;
    for (int i = 0; i < pins.length; i++) {
        if (pins[i][5] == 0 || pins[i][4] == 1) continue;
        pins[i][0] += pins[i][2] * dt;
        pins[i][1] += pins[i][3] * dt;
        if (pins[i][0] < -halfPlay) {
            pins[i][0] = -halfPlay;
            pins[i][2] = Math.abs(pins[i][2]) * 0.35;
        }
        if (pins[i][0] > halfPlay) {
            pins[i][0] = halfPlay;
            pins[i][2] = -Math.abs(pins[i][2]) * 0.35;
        }
        if (pins[i][1] > laneLen - 0.35) {
            pins[i][1] = laneLen - 0.35;
            pins[i][3] *= -0.25;
        }
        if (pins[i][1] < laneLen - 4.3) {
            pins[i][1] = laneLen - 4.3;
            pins[i][3] = Math.abs(pins[i][3]) * 0.2;
        }
    }
}

void resolvePinPins() {
    double minDist = pinR * 2.0;
    for (int i = 0; i < pins.length; i++) {
        if (pins[i][5] == 0) continue;
        for (int j = i + 1; j < pins.length; j++) {
            if (pins[j][5] == 0) continue;
            double du = pins[j][0] - pins[i][0];
            double dv = pins[j][1] - pins[i][1];
            double d2 = du * du + dv * dv;
            if (d2 >= minDist * minDist || d2 < 0.000001) continue;

            double d = Math.sqrt(d2);
            double nu = du / d;
            double nv = dv / d;
            double overlap = minDist - d;

            if (pins[i][4] == 1 && pins[j][4] == 1) continue;

            if (pins[i][4] == 0 && pins[j][4] == 0) {
                pins[i][0] -= nu * overlap * 0.5;
                pins[i][1] -= nv * overlap * 0.5;
                pins[j][0] += nu * overlap * 0.5;
                pins[j][1] += nv * overlap * 0.5;

                double rel = (pins[i][2] - pins[j][2]) * nu + (pins[i][3] - pins[j][3]) * nv;
                if (rel > 0) {
                    double imp = rel * 0.55;
                    pins[i][2] -= imp * nu;
                    pins[i][3] -= imp * nv;
                    pins[j][2] += imp * nu;
                    pins[j][3] += imp * nv;
                    if (rel > 0.18) playPinSound(rel * 0.7);
                }
            } else if (pins[i][4] == 0) {
                pins[i][0] -= nu * overlap;
                pins[i][1] -= nv * overlap;
                pinKnock(j, pins[i][2] * 0.85 + nu * 0.08, pins[i][3] * 0.85 + nv * 0.08);
                pins[i][2] *= 0.45;
                pins[i][3] *= 0.45;
            } else {
                pins[j][0] += nu * overlap;
                pins[j][1] += nv * overlap;
                pinKnock(i, pins[j][2] * 0.85 - nu * 0.08, pins[j][3] * 0.85 - nv * 0.08);
                pins[j][2] *= 0.45;
                pins[j][3] *= 0.45;
            }
        }
    }
}

void pinKnock(int i, double vu, double vv) {
    if (pins[i][4] == 1) {
        pins[i][4] = 0;
        pins[i][6] = 1.5;
    }
    double sp = Math.sqrt(vu * vu + vv * vv);
    if (sp > 0.03) {
        pins[i][7] = vu / sp;
        pins[i][8] = vv / sp;
    }
}

void updatePinFall() {
    for (int i = 0; i < pins.length; i++) {
        if (pins[i][5] == 0 || pins[i][4] == 1) continue;

        double sp = Math.sqrt(pins[i][2] * pins[i][2] + pins[i][3] * pins[i][3]);
        if (sp > 0.02) {
            pins[i][7] = pins[i][2] / sp;
            pins[i][8] = pins[i][3] / sp;
        }

        pins[i][6] += (90.0 - pins[i][6]) * 0.24 + 0.35;
        if (pins[i][6] > 90.0) pins[i][6] = 90.0;

        pins[i][2] *= 0.93;
        pins[i][3] *= 0.93;
        if (Math.abs(pins[i][2]) < 0.008) pins[i][2] = 0;
        if (Math.abs(pins[i][3]) < 0.008) pins[i][3] = 0;
    }
}

void playPinSound(double force) {
    if (rollTicks - lastPinSound < 4) return;
    lastPinSound = rollTicks;
    float vol = 0.45f;
    float pitch = 0.85f + (float)Math.random() * 0.3f;
    if (force > 0.5) vol = 0.65f;
    client.playSound("random.successful_hit", vol, pitch);
}

void updateTrail() {
    if (ballActive && rollTicks % 1 == 0) {
        trail[trailIndex][0] = ballU;
        trail[trailIndex][1] = ballV;
        trail[trailIndex][2] = 1.0;
        trail[trailIndex][3] = ballDrop;
        trailIndex = (trailIndex + 1) % trail.length;
    }
    for (int i = 0; i < trail.length; i++) {
        if (trail[i][2] > 0) trail[i][2] -= 0.055;
    }
}

void finalizeRoll() {
    int left = countStanding();
    int knocked = pinsAtStart - left;
    if (knocked < 0) knocked = 0;
    if (knocked > 10) knocked = 10;

    frameRolls[frame][ballNo] = knocked;
    frameCount[frame] = ballNo + 1;

    boolean strike = knocked == 10 && (ballNo == 0 || frame == 9);
    boolean spare = !strike && knocked == pinsAtStart && pinsAtStart > 0 && ballNo > 0;

    if (strike) {
        strikeCount++;
        showBanner("STRIKE!", 0xFFD166);
        spawnConfetti(laneToWorldX(0, laneLen - 2.2), laneToWorldZ(0, laneLen - 2.2), startY + 2.0, 220);
        client.playSound("random.levelup", 1.0f, 1.0f);
    } else if (spare) {
        spareCount++;
        showBanner("SPARE!", 0xFFE096);
        spawnConfetti(laneToWorldX(0, laneLen - 2.2), laneToWorldZ(0, laneLen - 2.2), startY + 1.6, 100);
        client.playSound("random.orb", 1.0f, 1.15f);
    } else if (knocked == 0) {
        if (ballInGutter) showBanner("GUTTER BALL", 0xFF6B6B);
        else showBanner("MISS", 0x9FB3C8);
        client.playSound("random.pop", 0.7f, 0.8f);
    } else {
        showBanner("+" + knocked + " PINS", 0xFFE096);
    }

    gameState = ST_PAUSE;
    pauseTicks = 34;
    settleTicks = 0;
}

void afterRoll() {
    boolean rack = false;

    if (frame == 9) {
        if (ballNo == 0) {
            ballNo = 1;
            rack = frameRolls[9][0] == 10;
        } else if (ballNo == 1) {
            int r0 = frameRolls[9][0];
            int r1 = frameRolls[9][1];
            boolean third = r0 == 10 || r0 + r1 == 10;
            if (!third) {
                gameOver();
                return;
            }
            ballNo = 2;
            rack = (r0 == 10 && r1 == 10) || (r0 < 10 && r0 + r1 == 10);
        } else {
            gameOver();
            return;
        }
    } else {
        if (ballNo == 0) {
            if (frameRolls[frame][0] == 10) {
                frame++;
                ballNo = 0;
                rack = true;
            } else {
                ballNo = 1;
                rack = false;
            }
        } else {
            frame++;
            ballNo = 0;
            rack = true;
        }
    }

    if (rack) resetPins();
    else clearDeadwood();
    resetBall();
    banner = "";
    gameState = ST_AIM;
    // A new frame hands the lane to the other player.
    if (netRole != 0 && ballNo == 0) swapSheet();
}

void gameOver() {
    if (netRole != 0) {
        if (!otherDone) {
            swapSheet();
            otherDone = true;
            resetPins();
            resetBall();
            banner = "";
            gameState = ST_AIM;
            return;
        }
        gameState = ST_OVER;
        banner = "";
        ballActive = false;
        tallyMatch();
        return;
    }
    gameState = ST_OVER;
    banner = "";
    ballActive = false;
    int score = finalScore();
    client.print(util.color("&7[&bBOWL&7] &fFinal score: &b" + score
        + " &7(" + ratingFor(score) + ")  &8|  &7" + strikeCount + " strikes, "
        + spareCount + " spares"));
    if (score >= 100) {
        spawnConfetti(laneToWorldX(0, laneLen - 2.2), laneToWorldZ(0, laneLen - 2.2), startY + 2.2, 220);
        client.playSound("random.levelup", 1.0f, 1.1f);
    }
}

void showBanner(String text, int color) {
    banner = text;
    bannerColor = color;
    bannerUntil = client.time() + 2600;
}

int rollAt(int index) {
    int k = 0;
    for (int f = 0; f < 10; f++) {
        for (int r = 0; r < 3; r++) {
            if (r < frameCount[f]) {
                if (k == index) return frameRolls[f][r];
                k++;
            }
        }
    }
    return -1;
}

int[] calcScores() {
    int[] result = new int[10];
    int total = 0;
    boolean valid = true;
    int idx = 0;

    for (int f = 0; f < 10; f++) {
        if (!valid) {
            result[f] = -1;
            idx += Math.max(1, frameCount[f]);
            continue;
        }

        int r0 = rollAt(idx);
        if (r0 < 0) {
            result[f] = -1;
            valid = false;
            continue;
        }

        if (r0 == 10) {
            int r1 = rollAt(idx + 1);
            int r2 = rollAt(idx + 2);
            if (r1 < 0 || r2 < 0) {
                result[f] = -1;
                valid = false;
                idx++;
                continue;
            }
            total += 10 + r1 + r2;
            result[f] = total;
            idx++;
        } else {
            int r1 = rollAt(idx + 1);
            if (r1 < 0) {
                result[f] = -1;
                valid = false;
                idx += 2;
                continue;
            }
            if (r0 + r1 == 10) {
                int r2 = rollAt(idx + 2);
                if (r2 < 0) {
                    result[f] = -1;
                    valid = false;
                    idx += 2;
                    continue;
                }
                total += 10 + r2;
                result[f] = total;
                idx += 2;
            } else {
                total += r0 + r1;
                result[f] = total;
                idx += 2;
            }
        }
    }

    return result;
}

int finalScore() {
    int[] scores = calcScores();
    for (int i = 9; i >= 0; i--) {
        if (scores[i] >= 0) return scores[i];
    }
    return 0;
}

int lastKnownScore() {
    return finalScore();
}

String ratingFor(int score) {
    if (score >= 300) return "PERFECT GAME";
    if (score >= 220) return "ALLEY LEGEND";
    if (score >= 170) return "PRO BOWLER";
    if (score >= 120) return "SOLID GAME";
    if (score >= 80) return "NICE TRY";
    return "ROOKIE";
}

String rollMark(int f, int r) {
    if (f >= 10 || r >= frameCount[f]) return "";
    int v = frameRolls[f][r];
    if (r == 0 && v == 10) return "X";
    if (r == 1 && frameRolls[f][0] < 10 && frameRolls[f][0] + v == 10) return "/";
    if (v == 0) return "-";
    return "" + v;
}

String tenthMark(int r) {
    if (r >= frameCount[9]) return "";
    int v = frameRolls[9][r];
    if (v == 10) return "X";
    if (v == 0) return "-";
    if (r == 1 && frameRolls[9][0] < 10 && frameRolls[9][0] + v == 10) return "/";
    if (r == 2) {
        int r0 = frameRolls[9][0];
        int r1 = frameRolls[9][1];
        if (r0 == 10 && r1 < 10 && r1 + v == 10) return "/";
    }
    return "" + v;
}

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

    drawLane();
    if (canAct()) drawAimPreview(partialTicks);
    drawPins(partialTicks);
    drawBall(partialTicks);
    drawConfetti(partialTicks);

    gl.enable(2884);
    gl.texture2d(true);
    gl.enableItemLighting(false);
    gl.pop();
}

void drawLane() {
    double half = laneW * 0.5;
    double outer = half + gutterW;

    drawLaneBox(-outer - 0.16, -3.6, outer + 0.16, laneLen + 0.20, 0.0, 0.035, 24, 22, 22, 255);
    drawLaneBox(-outer, -3.4, outer, laneLen + 0.10, 0.035, 0.012, 40, 34, 31, 255);

    drawLaneBox(-half, -3.4, half, 0.0, 0.047, 0.018, 98, 68, 42, 255);

    drawLaneBox(-half, 0.0, half, laneLen - 0.10, 0.0, laneY - 0.012, 74, 50, 31, 255);
    drawLaneBox(-half, 0.0, half, laneLen - 4.05, laneY - 0.012, 0.012, 198, 150, 96, 255);

    drawLaneBox(-half - 0.02, laneLen - 4.05, half + 0.02, laneLen - 0.08, laneY - 0.013, 0.014,
        142, 101, 62, 255);

    drawLaneBox(-outer, -3.4, -half, laneLen - 0.10, 0.035, 0.02, 31, 27, 26, 255);
    drawLaneBox(half, -3.4, outer, laneLen - 0.10, 0.035, 0.02, 31, 27, 26, 255);

    drawLaneBox(-outer - 0.07, -3.4, -outer, laneLen - 0.10, 0.045, 0.30, 63, 55, 49, 255);
    drawLaneBox(outer, -3.4, outer + 0.07, laneLen - 0.10, 0.045, 0.30, 63, 55, 49, 255);
    drawLaneBox(-outer - 0.075, -3.4, -outer, laneLen - 0.10, 0.338, 0.028, 205, 155, 75, 255);
    drawLaneBox(outer, -3.4, outer + 0.075, laneLen - 0.10, 0.338, 0.028, 205, 155, 75, 255);

    for (int i = 0; i < 6; i++) {
        double v = 1.8 + i * 3.2;
        drawLaneBox(-outer - 0.09, v, -outer - 0.03, v + 0.22, 0.28, 0.035, 255, 195, 100, 255);
        drawLaneBox(outer + 0.03, v, outer + 0.09, v + 0.22, 0.28, 0.035, 255, 195, 100, 255);
    }

    drawLaneBox(-half, 0.10, half, 0.18, laneY + 0.006, 0.004, 150, 28, 34, 235);
    drawLaneBox(-half - 0.02, -0.015, half + 0.02, 0.015, laneY + 0.005, 0.002, 236, 213, 167, 150);

    for (int i = 0; i < 7; i++) {
        double u = -1.05 + i * 0.35;
        double v = 4.95;
        drawLaneBox(u - 0.012, v - 0.26, u + 0.012, v - 0.04, laneY + 0.006, 0.003, 226, 166, 64, 190);
        drawLaneTriangle(u - 0.075, v - 0.08, u + 0.075, v - 0.08, u, v + 0.20,
            laneY + 0.0063, 226, 166, 64, 190);
    }

    for (int i = 0; i < 10; i++) {
        double u = pins[i][9];
        double v = pins[i][10];
        drawFlatCircle(laneToWorldX(u, v), startY + laneY + 0.007, laneToWorldZ(u, v),
            0.055, 245, 235, 205, 75, 12);
    }

    drawLaneBox(-outer - 0.11, laneLen - 0.05, outer + 0.11, laneLen + 0.10, 0.02, 2.25, 42, 30, 22, 255);
    drawLaneBox(-outer - 0.10, laneLen - 0.075, outer + 0.10, laneLen - 0.045, 1.02, 0.045, 210, 160, 80, 255);
    drawLaneBox(-outer - 0.10, laneLen - 0.075, outer + 0.10, laneLen - 0.045, 1.98, 0.035, 210, 160, 80, 255);

    drawLaneBox(-outer - 0.06, laneLen - 4.10, -outer, laneLen - 0.06, 0.05, 0.92, 45, 32, 24, 255);
    drawLaneBox(outer, laneLen - 4.10, outer + 0.06, laneLen - 0.06, 0.05, 0.92, 45, 32, 24, 255);
    drawLaneBox(-outer - 0.065, laneLen - 4.10, -outer + 0.01, laneLen - 0.06, 0.968, 0.028, 210, 160, 80, 255);
    drawLaneBox(outer - 0.01, laneLen - 4.10, outer + 0.065, laneLen - 0.06, 0.968, 0.028, 210, 160, 80, 255);
}

void drawAimPreview(float partialTicks) {
    if (!showGuide || (gameState != ST_AIM && gameState != ST_CHARGE)) return;
    if (!aimValid) return;

    double speed = 0.34 + 0.58 * (chargePower / 100.0);
    double pu = ballU;
    double pv = ballV;
    double vu = aimDirU * speed;
    double vv = aimDirV * speed;
    int count = 0;
    aimPathU[count] = pu;
    aimPathV[count] = pv;
    count++;

    boolean inLane = true;
    boolean hitPin = false;

    for (int tick = 0; tick < 110; tick++) {
        vu += ballSpin * 0.0018 * (Math.abs(vv) / 0.8 + 0.2);
        pu += vu;
        pv += vv;
        vu *= 0.9775;
        vv *= 0.9775;

        if (Math.abs(pu) > laneW * 0.5 + 0.02) {
            inLane = false;
            aimPathU[count] = pu;
            aimPathV[count] = pv;
            count++;
            break;
        }
        if (pv > laneLen - 0.42) {
            aimPathU[count] = pu;
            aimPathV[count] = pv;
            count++;
            break;
        }

        aimPathU[count] = pu;
        aimPathV[count] = pv;
        count++;

        double pinSum = ballR + pinR;
        for (int i = 0; i < pins.length; i++) {
            if (pins[i][5] == 0 || pins[i][4] == 0) continue;
            double du = pu - pins[i][0];
            double dv = pv - pins[i][1];
            if (du * du + dv * dv <= pinSum * pinSum) {
                hitPin = true;
                break;
            }
        }

        if (hitPin) break;
        if (pv > laneLen - 1.25) break;
    }

    if (count < 2) return;

    gl.depthMask(false);

    for (int layer = 0; layer < 4; layer++) {
        double width = 0.34;
        double yOff = laneY + 0.023;
        int alpha = 35;
        if (layer == 1) {
            width = 0.22;
            yOff = laneY + 0.0235;
            alpha = 150;
        } else if (layer == 2) {
            width = 0.105;
            yOff = laneY + 0.0245;
            alpha = 225;
        } else if (layer == 3) {
            width = 0.038;
            yOff = laneY + 0.0255;
            alpha = 255;
        }

        for (int i = 0; i < count - 1; i++) {
            double u0 = aimPathU[i];
            double v0 = aimPathV[i];
            double u1 = aimPathU[i + 1];
            double v1 = aimPathV[i + 1];
            boolean red = Math.abs((u0 + u1) * 0.5) > laneW * 0.5 - 0.02;

            int r = 10, g = 18, b = 24;
            if (layer == 0) {
                r = red ? 255 : 255;
                g = red ? 80 : 210;
                b = red ? 80 : 110;
            } else if (layer == 2) {
                r = red ? 255 : 255;
                g = red ? 120 : 225;
                b = red ? 120 : 160;
            } else if (layer == 3) {
                r = red ? 255 : 255;
                g = red ? 205 : 250;
                b = red ? 205 : 230;
            }

            drawAimSegment(u0, v0, u1, v1, width, yOff, r, g, b, alpha);
        }
    }

    double lastU = aimPathU[count - 1];
    double lastV = aimPathV[count - 1];
    int cr = 255, cg = 210, cb = 90;
    if (!inLane) {
        cr = 255;
        cg = 80;
        cb = 80;
    } else if (hitPin) {
        cr = 255;
        cg = 235;
        cb = 170;
    }

    double mx = laneToWorldX(lastU, lastV);
    double mz = laneToWorldZ(lastU, lastV);
    double pulse = 1.0 + Math.sin(client.time() / 180.0) * 0.08;

    drawFlatCircle(mx, startY + laneY + 0.023, mz, 0.30, 8, 12, 16, 155, 28);
    drawFlatRing(mx, startY + laneY + 0.026, mz, 0.17, 0.24, cr, cg, cb, 235, 28);
    drawFlatCircle(mx, startY + laneY + 0.027, mz, 0.052, 245, 252, 255, 250, 16);
    drawTargetBeam(mx, startY + laneY + 0.03, mz, 0.78, cr, cg, cb);
    drawAimDiamond(mx, startY + laneY + 0.88, mz, 0.10 * pulse, cr, cg, cb, 235);

    gl.depthMask(true);
}

void drawPins(float partialTicks) {
    for (int i = 0; i < pins.length; i++) {
        if (pins[i][5] == 0) continue;

        double u = pins[i][11] + (pins[i][0] - pins[i][11]) * partialTicks;
        double v = pins[i][12] + (pins[i][1] - pins[i][12]) * partialTicks;
        double tilt = pins[i][13] + (pins[i][6] - pins[i][13]) * partialTicks;
        double wx = laneToWorldX(u, v);
        double wz = laneToWorldZ(u, v);

        if (pins[i][4] == 1) {
            drawFlatCircle(wx, startY + laneY + 0.006, wz, 0.185, 15, 10, 8, 105, 12);
        }

        double fwU = pins[i][7];
        double fwV = pins[i][8];
        double fwx = fwU * perpX + fwV * dirX;
        double fwz = fwU * perpZ + fwV * dirZ;
        if (Math.abs(fwx) + Math.abs(fwz) < 0.001) {
            fwx = dirX;
            fwz = dirZ;
        }

        gl.push();
        gl.translate(wx, startY + laneY, wz);
        if (tilt > 0.05) gl.rotate(tilt, fwz, 0.0, -fwx);
        drawPinBody();
        gl.pop();
    }
}

void drawPinBody() {
    drawCylinder(0.0, 0.012, 0.153, 0.148, 10, 226, 220, 207, 255, false);
    drawCylinder(0.012, 0.085, 0.140, 0.126, 10, 244, 241, 231, 255, false);
    drawCylinder(0.085, 0.235, 0.126, 0.094, 10, 248, 245, 236, 255, false);
    drawCylinder(0.235, 0.292, 0.094, 0.064, 10, 250, 248, 239, 255, false);
    drawCylinder(0.296, 0.318, 0.066, 0.064, 10, 194, 31, 42, 255, false);
    drawCylinder(0.318, 0.338, 0.064, 0.063, 10, 248, 245, 236, 255, false);
    drawCylinder(0.338, 0.360, 0.063, 0.062, 10, 194, 31, 42, 255, false);
    drawCylinder(0.360, 0.462, 0.062, 0.083, 10, 248, 245, 236, 255, false);
    drawCylinder(0.462, 0.500, 0.083, 0.074, 10, 251, 249, 241, 255, false);
    gl.push();
    gl.translate(0.0, 0.500, 0.0);
    drawBallSphere(0.075, 247, 243, 233);
    gl.pop();
}

void drawBall(float partialTicks) {
    for (int i = 0; i < trail.length; i++) {
        if (trail[i][2] <= 0) continue;
        double u = trail[i][0];
        double v = trail[i][1];
        double drop = trail[i][3];
        double y = startY + laneY + 0.012 - drop * 0.62;
        int a = (int)(trail[i][2] * 70);
        drawFlatCircle(laneToWorldX(u, v), y, laneToWorldZ(u, v),
            0.10 + (1.0 - trail[i][2]) * 0.08, ballRGB[0], ballRGB[1], ballRGB[2], a, 10);
    }

    double u = ballPrevU + (ballU - ballPrevU) * partialTicks;
    double v = ballPrevV + (ballV - ballPrevV) * partialTicks;
    double drop = ballDropPrev + (ballDrop - ballDropPrev) * partialTicks;
    double wx = laneToWorldX(u, v);
    double wz = laneToWorldZ(u, v);
    double wy = startY + laneY + ballR - drop;

    drawFlatCircle(wx, startY + laneY + 0.008 - drop * 0.55, wz, ballR * 1.02,
        10, 8, 6, 115, 12);

    gl.push();
    gl.translate(wx, wy, wz);
    drawBallSphere(ballR, ballRGB[0], ballRGB[1], ballRGB[2]);
    gl.rotate(ballRot, perpX, 0.0, perpZ);
    drawFingerHole(-0.070, 0.140, 0.120);
    drawFingerHole(0.038, 0.172, 0.086);
    drawFingerHole(-0.018, 0.086, 0.176);
    gl.pop();
}

void drawFingerHole(double x, double y, double z) {
    double len = Math.sqrt(x * x + y * y + z * z);
    if (len < 0.001) return;
    double px = x / len * ballR * 0.84;
    double py = y / len * ballR * 0.84;
    double pz = z / len * ballR * 0.84;
    gl.push();
    gl.translate(px, py, pz);
    drawDarkSphere(0.036);
    gl.pop();
}

void drawDarkSphere(double radius) {
    int stacks = 6;
    int slices = 8;
    gl.begin(7);
    for (int i = 0; i < stacks; i++) {
        double l0 = Math.PI * (-0.5 + (double)i / stacks);
        double l1 = Math.PI * (-0.5 + (double)(i + 1) / stacks);
        double y0 = radius * Math.sin(l0);
        double r0 = radius * Math.cos(l0);
        double y1 = radius * Math.sin(l1);
        double r1 = radius * Math.cos(l1);
        for (int j = 0; j < slices; j++) {
            double a0 = Math.PI * 2.0 * j / slices;
            double a1 = Math.PI * 2.0 * (j + 1) / slices;
            gl.color(9, 10, 14, 255);
            gl.vertex3(r0 * Math.cos(a0), y0, r0 * Math.sin(a0));
            gl.vertex3(r0 * Math.cos(a1), y0, r0 * Math.sin(a1));
            gl.vertex3(r1 * Math.cos(a1), y1, r1 * Math.sin(a1));
            gl.vertex3(r1 * Math.cos(a0), y1, r1 * Math.sin(a0));
        }
    }
    gl.end();
}

void spawnConfetti(double cx, double cy, double cz, int count) {
    if (confetti == null) confetti = new double[280][16];
    int spawned = 0;
    for (int i = 0; i < confetti.length && spawned < count; i++) {
        if (confetti[i][0] == 1) continue;

        confetti[i][0] = 1;
        confetti[i][1] = cx + (Math.random() - 0.5) * 1.8;
        confetti[i][2] = cy + Math.random() * 0.8;
        confetti[i][3] = cz + (Math.random() - 0.5) * 1.8;
        confetti[i][12] = confetti[i][1];
        confetti[i][13] = confetti[i][2];
        confetti[i][14] = confetti[i][3];

        double vx = (Math.random() - 0.5) * 0.16;
        double vy = 0.10 + Math.random() * 0.16;
        double vz = (Math.random() - 0.5) * 0.16;
        confetti[i][4] = vx;
        confetti[i][5] = vy;
        confetti[i][6] = vz;

        int pick = (int)(Math.random() * 5);
        if (pick == 0) {
            confetti[i][7] = 255; confetti[i][8] = 209; confetti[i][9] = 102;
        } else if (pick == 1) {
            confetti[i][7] = 80; confetti[i][8] = 225; confetti[i][9] = 255;
        } else if (pick == 2) {
            confetti[i][7] = 255; confetti[i][8] = 100; confetti[i][9] = 140;
        } else if (pick == 3) {
            confetti[i][7] = 135; confetti[i][8] = 255; confetti[i][9] = 160;
        } else {
            confetti[i][7] = 255; confetti[i][8] = 255; confetti[i][9] = 255;
        }

        confetti[i][10] = 0;
        confetti[i][11] = 45 + Math.random() * 45;
        confetti[i][15] = Math.random() * 360.0;
        spawned++;
    }
}

void updateConfetti() {
    if (confetti == null) return;
    for (int i = 0; i < confetti.length; i++) {
        if (confetti[i][0] == 0) continue;
        confetti[i][12] = confetti[i][1];
        confetti[i][13] = confetti[i][2];
        confetti[i][14] = confetti[i][3];
        confetti[i][1] += confetti[i][4];
        confetti[i][2] += confetti[i][5];
        confetti[i][3] += confetti[i][6];
        confetti[i][5] -= 0.012;

        if (confetti[i][2] < startY + laneY + 0.02) {
            confetti[i][2] = startY + laneY + 0.02;
            confetti[i][5] *= -0.28;
            confetti[i][4] *= 0.7;
            confetti[i][6] *= 0.7;
        }

        confetti[i][10]++;
        confetti[i][15] += 7.0;
        if (confetti[i][10] >= confetti[i][11]) confetti[i][0] = 0;
    }
}

void drawConfetti(float partialTicks) {
    if (confetti == null || client.getPlayer() == null) return;
    float viewerYaw = client.getPlayer().getYaw();
    float viewerPitch = client.getPlayer().getPitch();

    gl.depthMask(false);
    for (int i = 0; i < confetti.length; i++) {
        if (confetti[i][0] == 0) continue;

        double x = confetti[i][12] + (confetti[i][1] - confetti[i][12]) * partialTicks;
        double y = confetti[i][13] + (confetti[i][2] - confetti[i][13]) * partialTicks;
        double z = confetti[i][14] + (confetti[i][3] - confetti[i][14]) * partialTicks;
        double life = confetti[i][10] / confetti[i][11];
        int alpha = 255;
        if (life > 0.65) alpha = (int)(255 * (1.0 - (life - 0.65) / 0.35));
        if (alpha <= 5) continue;

        double size = 0.105;
        gl.push();
        gl.translate(x, y, z);
        gl.rotate(180.0f - viewerYaw, 0.0, 1.0, 0.0);
        gl.rotate(-viewerPitch, 1.0, 0.0, 0.0);
        gl.rotate(confetti[i][15], 0.0, 0.0, 1.0);
        gl.color((int)confetti[i][7], (int)confetti[i][8], (int)confetti[i][9], alpha);
        gl.begin(7);
        gl.vertex3(-size, -size, 0.0);
        gl.vertex3(-size, size, 0.0);
        gl.vertex3(size, size, 0.0);
        gl.vertex3(size, -size, 0.0);
        gl.end();
        gl.pop();
    }
    gl.depthMask(true);
}

void drawSmallDot(double u, double v, double size, int r, int g, int b, int a) {
    drawLaneBox(u - size * 0.5, v - size * 0.5, u + size * 0.5, v + size * 0.5,
        laneY + 0.014, 0.012, r, g, b, a);
}

void drawAimSegment(double u0, double v0, double u1, double v1, double width,
                    double yOff, int r, int g, int b, int a) {
    double du = u1 - u0;
    double dv = v1 - v0;
    double len = Math.sqrt(du * du + dv * dv);
    if (len < 0.0001) return;

    double halfW = width * 0.5;
    double nu = -dv / len * halfW;
    double nv = du / len * halfW;

    double x0 = laneToWorldX(u0 + nu, v0 + nv);
    double z0 = laneToWorldZ(u0 + nu, v0 + nv);
    double x1 = laneToWorldX(u0 - nu, v0 - nv);
    double z1 = laneToWorldZ(u0 - nu, v0 - nv);
    double x2 = laneToWorldX(u1 - nu, v1 - nv);
    double z2 = laneToWorldZ(u1 - nu, v1 - nv);
    double x3 = laneToWorldX(u1 + nu, v1 + nv);
    double z3 = laneToWorldZ(u1 + nu, v1 + nv);
    double y = startY + yOff;

    gl.color(r, g, b, a);
    gl.begin(7);
    gl.vertex3(x0, y, z0);
    gl.vertex3(x1, y, z1);
    gl.vertex3(x2, y, z2);
    gl.vertex3(x3, y, z3);
    gl.end();
}

void drawFlatRing(double cx, double cy, double cz, double inner, double outer,
                  int r, int g, int b, int a, int segments) {
    gl.color(r, g, b, a);
    gl.begin(7);
    for (int i = 0; i < segments; i++) {
        double a0 = Math.PI * 2.0 * i / segments;
        double a1 = Math.PI * 2.0 * (i + 1) / segments;
        double c0 = Math.cos(a0);
        double s0 = Math.sin(a0);
        double c1 = Math.cos(a1);
        double s1 = Math.sin(a1);
        gl.vertex3(cx + c0 * outer, cy, cz + s0 * outer);
        gl.vertex3(cx + c1 * outer, cy, cz + s1 * outer);
        gl.vertex3(cx + c1 * inner, cy, cz + s1 * inner);
        gl.vertex3(cx + c0 * inner, cy, cz + s0 * inner);
    }
    gl.end();
}

void drawTargetBeam(double cx, double y0, double cz, double height, int r, int g, int b) {
    drawBox3D(cx - 0.015, y0, cz - 0.015, 0.03, height, 0.03, r, g, b, 65);
}

void drawAimDiamond(double cx, double cy, double cz, double size,
                    int r, int g, int b, int a) {
    drawDiamondShape(cx, cy, cz, size * 1.75, r, g, b, 38);
    drawDiamondShape(cx, cy, cz, size, r, g, b, a);
}

void drawDiamondShape(double cx, double cy, double cz, double size,
                      int r, int g, int b, int a) {
    double top = size * 1.55;
    double bottom = -size * 1.25;
    double w = size * 0.78;

    gl.begin(4);
    gl.color(r, g, b, a);
    gl.vertex3(cx, cy + top, cz);
    gl.vertex3(cx - w, cy, cz);
    gl.vertex3(cx, cy, cz - w);
    gl.vertex3(cx, cy + top, cz);
    gl.vertex3(cx, cy, cz - w);
    gl.vertex3(cx + w, cy, cz);
    gl.vertex3(cx, cy + top, cz);
    gl.vertex3(cx + w, cy, cz);
    gl.vertex3(cx, cy, cz + w);
    gl.vertex3(cx, cy + top, cz);
    gl.vertex3(cx, cy, cz + w);
    gl.vertex3(cx - w, cy, cz);

    gl.color((int)(r * 0.58), (int)(g * 0.58), (int)(b * 0.58), a);
    gl.vertex3(cx, cy + bottom, cz);
    gl.vertex3(cx, cy, cz - w);
    gl.vertex3(cx - w, cy, cz);
    gl.vertex3(cx, cy + bottom, cz);
    gl.vertex3(cx + w, cy, cz);
    gl.vertex3(cx, cy, cz - w);
    gl.vertex3(cx, cy + bottom, cz);
    gl.vertex3(cx, cy, cz + w);
    gl.vertex3(cx + w, cy, cz);
    gl.vertex3(cx, cy + bottom, cz);
    gl.vertex3(cx - w, cy, cz);
    gl.vertex3(cx, cy, cz + w);
    gl.end();
}

void drawLaneBox(double u0, double v0, double u1, double v1, double yOff, double h,
                 int r, int g, int b, int a) {
    double x1 = laneToWorldX(u0, v0);
    double z1 = laneToWorldZ(u0, v0);
    double x2 = laneToWorldX(u1, v1);
    double z2 = laneToWorldZ(u1, v1);
    double x = Math.min(x1, x2);
    double z = Math.min(z1, z2);
    double w = Math.abs(x2 - x1);
    double d = Math.abs(z2 - z1);
    if (w < 0.0005 || d < 0.0005) return;
    drawBox3D(x, startY + yOff, z, w, h, d, r, g, b, a);
}

void drawLaneTriangle(double u0, double v0, double u1, double v1, double u2, double v2,
                      double yOff, int r, int g, int b, int a) {
    gl.color(r, g, b, a);
    gl.begin(4);
    gl.vertex3(laneToWorldX(u0, v0), startY + yOff, laneToWorldZ(u0, v0));
    gl.vertex3(laneToWorldX(u1, v1), startY + yOff, laneToWorldZ(u1, v1));
    gl.vertex3(laneToWorldX(u2, v2), startY + yOff, laneToWorldZ(u2, v2));
    gl.end();
}

void drawFlatCircle(double cx, double cy, double cz, double radius, int r, int g, int b, int a, int segments) {
    gl.color(r, g, b, a);
    gl.begin(6);
    gl.vertex3(cx, cy, cz);
    for (int i = 0; i <= segments; i++) {
        double ang = Math.PI * 2.0 * i / segments;
        gl.vertex3(cx + Math.cos(ang) * radius, cy, cz + Math.sin(ang) * radius);
    }
    gl.end();
}

void drawCylinder(double y0, double y1, double r0, double r1, int segments,
                  int r, int g, int b, int a, boolean capTop) {
    gl.begin(7);
    for (int i = 0; i < segments; i++) {
        double a0 = Math.PI * 2.0 * i / segments;
        double a1 = Math.PI * 2.0 * (i + 1) / segments;
        double x00 = Math.cos(a0) * r0;
        double z00 = Math.sin(a0) * r0;
        double x01 = Math.cos(a1) * r0;
        double z01 = Math.sin(a1) * r0;
        double x10 = Math.cos(a0) * r1;
        double z10 = Math.sin(a0) * r1;
        double x11 = Math.cos(a1) * r1;
        double z11 = Math.sin(a1) * r1;

        double sh0 = 0.62 + 0.38 * Math.max(0.0, Math.cos(a0 - 0.7));
        double sh1 = 0.62 + 0.38 * Math.max(0.0, Math.cos(a1 - 0.7));
        gl.color(clamp255(r * sh0), clamp255(g * sh0), clamp255(b * sh0), a);
        gl.vertex3(x00, y0, z00);
        gl.color(clamp255(r * sh1), clamp255(g * sh1), clamp255(b * sh1), a);
        gl.vertex3(x01, y0, z01);
        gl.color(clamp255(r * sh1), clamp255(g * sh1), clamp255(b * sh1), a);
        gl.vertex3(x11, y1, z11);
        gl.color(clamp255(r * sh0), clamp255(g * sh0), clamp255(b * sh0), a);
        gl.vertex3(x10, y1, z10);
    }
    gl.end();

    if (capTop) {
        gl.color(r, g, b, a);
        gl.begin(6);
        gl.vertex3(0.0, y1, 0.0);
        for (int i = 0; i <= segments; i++) {
            double ang = Math.PI * 2.0 * i / segments;
            gl.vertex3(Math.cos(ang) * r1, y1, Math.sin(ang) * r1);
        }
        gl.end();
    }
}

void drawBallSphere(double radius, int r, int g, int b) {
    int stacks = 14;
    int slices = 16;
    double lx = -0.42;
    double ly = 0.78;
    double lz = 0.46;
    double ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
    lx /= ll;
    ly /= ll;
    lz /= ll;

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
            double nx0 = r0 * Math.cos(lon0);
            double nz0 = r0 * Math.sin(lon0);
            double nx1 = r0 * Math.cos(lon1);
            double nz1 = r0 * Math.sin(lon1);
            double nx2 = r1 * Math.cos(lon1);
            double nz2 = r1 * Math.sin(lon1);
            double nx3 = r1 * Math.cos(lon0);
            double nz3 = r1 * Math.sin(lon0);

            shadeVertex(nx0, y0, nz0, r, g, b, lx, ly, lz);
            gl.vertex3(nx0 * radius, y0 * radius, nz0 * radius);
            shadeVertex(nx1, y0, nz1, r, g, b, lx, ly, lz);
            gl.vertex3(nx1 * radius, y0 * radius, nz1 * radius);
            shadeVertex(nx2, y1, nz2, r, g, b, lx, ly, lz);
            gl.vertex3(nx2 * radius, y1 * radius, nz2 * radius);
            shadeVertex(nx3, y1, nz3, r, g, b, lx, ly, lz);
            gl.vertex3(nx3 * radius, y1 * radius, nz3 * radius);
        }
    }
    gl.end();
}

void shadeVertex(double nx, double ny, double nz, int r, int g, int b,
                 double lx, double ly, double lz) {
    double d = nx * lx + ny * ly + nz * lz;
    double sh = 0.44 + 0.56 * Math.max(0.0, d);
    if (d > 0.0) sh += Math.pow(d, 14.0) * 0.55;
    gl.color(clamp255(r * sh), clamp255(g * sh), clamp255(b * sh), 255);
}

int clamp255(double v) {
    if (v < 0) return 0;
    if (v > 255) return 255;
    return (int)v;
}

double laneToWorldX(double u, double v) {
    return startX + u * perpX + v * dirX;
}

double laneToWorldZ(double u, double v) {
    return startZ + u * perpZ + v * dirZ;
}

void drawBox3D(double x, double y, double z, double w, double h, double d,
               int r, int g, int b, int a) {
    gl.color(clamp255(r * 0.40), clamp255(g * 0.40), clamp255(b * 0.40), a);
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

    gl.color(clamp255(r * 0.75), clamp255(g * 0.75), clamp255(b * 0.75), a);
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

    gl.color(clamp255(r * 0.60), clamp255(g * 0.60), clamp255(b * 0.60), a);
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

void onRenderTick(float partialTicks) {
    if (!isSpawned) return;
    netPanel();
    if (!client.getScreen().equals("")) return;

    int[] display = client.getDisplaySize();
    float sx = display[0] / 2.0f;
    float sy = display[1] / 2.0f;
    if (netRole != 0 && !turnMine && gameState == ST_AIM) {
        drawCenteredText(turnText(), sx, sy + 24.0f, 0.95f, 0x7FE7FF);
        return;
    }
    if (netRole != 0 && peerID == -1) {
        drawCenteredText(turnText(), sx, sy + 24.0f, 0.95f, 0x7FE7FF);
        return;
    }

    if (gameState == ST_OVER) {
        drawResult(sx, sy);
        return;
    }

    if (client.time() < bannerUntil && !banner.equals("")) {
        drawBanner(sx, sy);
    }

    if (gameState == ST_CHARGE) {
        drawPowerBar(sx, sy);
    } else if (gameState == ST_ROLL) {
        drawCenteredText("rolling...", sx, sy + 24.0f, 0.95f, 0xFFFFFF);
        drawCenteredText("pins left  " + countStanding(), sx, sy + 40.0f, 0.66f, 0xBBBBBB);
    } else if (gameState == ST_AIM) {
        drawCenteredText("middle click to charge", sx, sy + 24.0f, 0.95f, 0xFFFFFF);
        drawCenteredText("look at the pins  |  scroll for power", sx, sy + 41.0f, 0.60f, 0xAAAAAA);
        if (!aimValid) {
            drawCenteredText("turn toward the pins", sx, sy + 56.0f, 0.68f, 0xFF6B6B);
        }
    }
}

void drawResult(float sx, float sy) {
    if (netRole != 0) {
        int mine = myScore(), theirs = oppScore();
        drawCenteredText(mine == theirs ? "draw" : (mine > theirs ? "victory" : "you are loser"), sx, sy - 22.0f, 2.8f, 0xFFD166);
        drawCenteredText("you " + mine + "  |  " + peerName + " " + theirs, sx, sy + 14.0f, 0.9f, 0xFFFFFF);
        drawCenteredText("middle click to play again", sx, sy + 36.0f, 0.68f, 0xCCCCCC);
        return;
    }
    int score = finalScore();
    boolean win = score >= 100;
    String text = win ? "victory" : "you are loser";
    int color = win ? 0x55FF55 : 0xFF5555;
    drawCenteredText(text, sx, sy - 22.0f, 2.8f, color);
    drawCenteredText("middle click to play again", sx, sy + 36.0f, 0.68f, 0xCCCCCC);
    drawCenteredText("U to pack up", sx, sy + 50.0f, 0.52f, 0x888888);
}

void drawScoreboard(float sx, float sy) {
    float x0 = sx - 170.0f;
    float y0 = 8.0f;
    float w = 340.0f;
    float h = 48.0f;

    render.roundedRect(x0 - 3.0f, y0 - 3.0f, x0 + w + 3.0f, y0 + h + 3.0f, 8.0f, 0x66000000);
    render.roundedRect(x0, y0, x0 + w, y0 + h, 7.0f, 0xE80A1424);
    render.rect(x0 + 2.0f, y0 + 1.0f, x0 + w - 2.0f, y0 + 3.0f, 0x6600E5FF);

    int[] scores = calcScores();

    for (int f = 0; f < 10; f++) {
        float cx = x0 + 8.0f + f * 28.0f + 14.0f;

        if (f == frame && gameState != ST_OVER) {
            render.roundedRect(cx - 12.5f, y0 + 3.0f, cx + 12.5f, y0 + h - 3.0f, 4.0f, 0x3500E5FF);
        }
        if (f > 0) {
            float sep = x0 + 8.0f + f * 28.0f;
            render.rect(sep, y0 + 7.0f, sep + 1.0f, y0 + h - 7.0f, 0x2200E5FF);
        }

        int frameCol = (f == frame && gameState != ST_OVER) ? 0xFFD166 : 0x8FA6B8;
        drawCenteredText("" + (f + 1), cx, y0 + 3.0f, 0.55f, frameCol);

        if (f == 9) {
            drawCenteredText(tenthMark(0), cx - 8.0f, y0 + 14.0f, 0.58f, 0xFFFFFF);
            drawCenteredText(tenthMark(1), cx, y0 + 14.0f, 0.58f, 0xFFFFFF);
            drawCenteredText(tenthMark(2), cx + 8.0f, y0 + 14.0f, 0.58f, 0xFFFFFF);
        } else if (frameCount[f] > 0) {
            if (frameRolls[f][0] == 10) {
                drawCenteredText("X", cx, y0 + 14.0f, 0.75f, 0xFFD166);
            } else {
                drawCenteredText(rollMark(f, 0), cx - 6.0f, y0 + 14.0f, 0.68f, 0xFFFFFF);
                if (frameCount[f] > 1) {
                    drawCenteredText(rollMark(f, 1), cx + 6.0f, y0 + 14.0f, 0.68f, 0xFFFFFF);
                }
            }
        }

        if (scores[f] >= 0) {
            drawCenteredText("" + scores[f], cx, y0 + 29.0f, 0.75f, 0xFFFFFF);
        } else {
            render.rect(cx - 1.0f, y0 + 33.0f, cx + 1.0f, y0 + 35.0f, 0x559FB3C8);
        }
    }

    drawCenteredText("TOTAL", x0 + w - 24.0f, y0 + 5.0f, 0.50f, 0x8FA6B8);
    drawCenteredText("" + lastKnownScore(), x0 + w - 24.0f, y0 + 17.0f, 0.92f, 0xFFD166);

    if (gameState == ST_OVER) {
        drawCenteredText("FINAL", sx, y0 + h + 5.0f, 0.62f, 0x9FB3C8);
    } else {
        drawCenteredText("FRAME " + (frame + 1) + " / 10   |   BALL " + (ballNo + 1)
            + "   |   PINS " + countStanding(), sx, y0 + h + 5.0f, 0.64f, 0xCFE8F5);
    }
}

void drawBanner(float sx, float sy) {
    float scale = 2.05f;
    float tw = render.getFontWidth(banner) * scale;
    float top = sy - 96.0f;
    if (top < 64.0f) top = 64.0f;
    render.text(banner, sx - tw * 0.5f, top, scale, bannerColor, true);
}

void drawPowerBar(float sx, float sy) {
    smoothCharge += (chargePower - smoothCharge) * 0.22;

    float w = 132.0f;
    float h = 7.0f;
    float x = sx - w * 0.5f;
    float y = sy + 21.0f;

    render.roundedRect(x - 4.0f, y - 4.0f, x + w + 4.0f, y + h + 4.0f, 6.0f, 0x77000000);
    render.roundedRect(x - 1.0f, y - 1.0f, x + w + 1.0f, y + h + 1.0f, 4.0f, 0xFF05080D);
    render.rect(x, y, x + w, y + h, 0xFF33404F);

    float fill = (float)(smoothCharge / 100.0) * w;
    if (fill > 2.0f) {
        render.roundedRect(x, y, x + fill, y + h, 3.0f, 0xFFF2A93B);
    }
    for (int i = 1; i <= 4; i++) {
        float tickX = x + w * (i * 0.2f);
        render.rect(tickX, y + 1.0f, tickX + 1.0f, y + h - 1.0f, 0x66FFFFFF);
    }

    drawCenteredText((int)chargePower + "%", sx, y + h + 5.0f, 0.68f, 0xFFFFFF);

    float sw = 92.0f;
    float sx0 = sx - sw * 0.5f;
    float sy0 = y + h + 20.0f;
    render.rect(sx0 - 1.0f, sy0 - 1.0f, sx0 + sw + 1.0f, sy0 + 5.0f, 0xFF05080D);
    render.rect(sx0, sy0, sx0 + sw, sy0 + 4.0f, 0xFF2A3646);
    render.rect(sx0 + sw * 0.5f, sy0, sx0 + sw * 0.5f + 1.0f, sy0 + 4.0f, 0x66FFFFFF);
    float mx = sx0 + sw * 0.5f + (float)ballSpin * (sw * 0.5f - 3.0f);
    render.rect(mx - 1.5f, sy0 - 2.0f, mx + 1.5f, sy0 + 6.0f, 0xFFFFD166);

    String spinText = "SPIN  " + (ballSpin < -0.02 ? "LEFT" : (ballSpin > 0.02 ? "RIGHT" : "STRAIGHT"));
    drawCenteredText(spinText, sx, sy0 + 7.0f, 0.55f, 0x8FA6B8);

    drawCenteredText("middle click to throw", sx, sy0 + 20.0f, 0.88f, 0xFFFF55);
    drawCenteredText("scroll power  |  hold A/D to curve", sx, sy0 + 34.0f, 0.58f, 0xAAAAAA);
    drawCenteredText("jump to cancel", sx, sy0 + 46.0f, 0.52f, 0xFF7777);
}

void drawSummary(float sx, float sy) {
    float w = 304.0f;
    float h = 194.0f;
    float x0 = sx - w * 0.5f;
    float y0 = sy - h * 0.5f + 10.0f;

    render.roundedRect(x0 - 4.0f, y0 - 4.0f, x0 + w + 4.0f, y0 + h + 4.0f, 12.0f, 0x88000000);
    render.roundedRect(x0, y0, x0 + w, y0 + h, 10.0f, 0xEF0A1424);
    render.rect(x0 + 2.0f, y0 + 1.0f, x0 + w - 2.0f, y0 + 3.0f, 0x7700E5FF);

    int score = finalScore();
    drawCenteredText("GAME OVER", sx, y0 + 15.0f, 1.55f, 0xFFD166);
    drawCenteredText("FINAL SCORE", sx, y0 + 47.0f, 0.62f, 0x9FB3C8);
    drawCenteredText("" + score, sx, y0 + 58.0f, 2.5f, 0xFFFFFF);
    drawCenteredText(ratingFor(score), sx, y0 + 102.0f, 0.92f, 0x7FE7FF);
    drawCenteredText(strikeCount + " STRIKES   |   " + spareCount + " SPARES",
        sx, y0 + 122.0f, 0.60f, 0x9FB3C8);

    render.rect(x0 + 22.0f, y0 + 140.0f, x0 + w - 22.0f, y0 + 141.0f, 0x3300E5FF);

    drawCenteredText("MIDDLE CLICK TO PLAY AGAIN", sx, y0 + 151.0f, 0.70f, 0xFFFFFF);
    drawCenteredText("R = RESTART  |  SPAWN KEY = PACK UP", sx, y0 + 167.0f, 0.50f, 0x8FA6B8);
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
    netQueue.add("/pc !BWL " + cmd + " " + myID + " " + args + " " + (client.time() % 100000L));
}

void netFlush() {
    if (netQueue.isEmpty() || client.time() - netLastSend < 1000L) return;
    netLastSend = client.time();
    client.chat(netQueue.remove(0));
}

void netLeave() {
    netQueue.clear();
    if (netRole != 0 && isSpawned) client.chat("/pc !BWL RM " + myID + " " + (client.time() % 100000L));
    netRole = 0;
    peerID = -1;
}

void netMsg(String text) {
    client.print(util.color("&7[&bBOWL&7] &f" + text));
}

// The command is located by its tag, so any party chat format works.
boolean onChat(String message, int type) {
    String clean = util.strip(message);
    int at = clean.indexOf("!BWL ");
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
    client.chat("/pc !BWL HI " + myID + " " + (client.time() % 100000L));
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
    if (pendingRound > netRound && gameState == ST_OVER) {
        netRound = pendingRound;
        resetGame();
    }
    if (!turnMine && gameState == ST_AIM && !netShots.isEmpty()) replay(netShots.remove(0));
}

void netData(String cmd, String[] a) {
    if (cmd.equals("TH")) netShots.add(a);
    else if (cmd.equals("RS")) pendingRound = Integer.parseInt(a[3]);
}

int shotSeed = 1;
int[][] otherRolls = new int[10][3];
int[] otherCount = new int[10];
int otherFrame = 0, otherStrikes = 0, otherSpares = 0;
boolean otherDone = false;   // the player who is not throwing has finished
int myMatches = 0, oppMatches = 0;

// Seeded so every client scatters the pins identically.
double pinNoise() {
    shotSeed = (int) ((shotSeed * 1103515245L + 12345L) & 0x7fffffffL);
    return (shotSeed >>> 8) / 8388608.0;
}

void resetSheets() {
    otherRolls = new int[10][3];
    otherCount = new int[10];
    otherFrame = 0;
    otherStrikes = 0;
    otherSpares = 0;
    otherDone = false;
}

void resetStats() {
    myMatches = 0;
    oppMatches = 0;
}

void swapSheet() {
    int[][] r = frameRolls; frameRolls = otherRolls; otherRolls = r;
    int[] c = frameCount; frameCount = otherCount; otherCount = c;
    int f = frame; frame = otherFrame; otherFrame = f;
    int k = strikeCount; strikeCount = otherStrikes; otherStrikes = k;
    int p = spareCount; spareCount = otherSpares; otherSpares = p;
    ballNo = 0;
    turnMine = !turnMine;
}

int parkedScore() {
    swapSheet();
    int score = finalScore();
    swapSheet();
    return score;
}

// swapSheet resets ballNo, so it is restored around the lookup.
int scoreFor(boolean mine) {
    if (mine == turnMine) return finalScore();
    int keep = ballNo;
    int score = parkedScore();
    ballNo = keep;
    return score;
}

int myScore() { return scoreFor(true); }
int oppScore() { return scoreFor(false); }

void tallyMatch() {
    int mine = myScore(), theirs = oppScore();
    if (mine > theirs) myMatches++;
    else if (theirs > mine) oppMatches++;
}

void netStart(double size) {
    laneLen = size;
    showGuide = modules.getSliderString(getScriptName(), "Aim Guide").equals("On");
    resetGame();
}

void replay(String[] a) {
    aimDirU = Double.parseDouble(a[3]);
    aimDirV = Double.parseDouble(a[4]);
    chargePower = Double.parseDouble(a[5]);
    ballSpin = Double.parseDouble(a[6]);
    shotSeed = Integer.parseInt(a[7]);
    aimValid = true;
    replaying = true;
    throwBall();
    replaying = false;
}

void netPanel() {
    if (netRole == 0) drawPanel("BOWLING", client.getUser(), "" + finalScore(), "Frame", "" + (frame + 1), 64f);
    else drawPanel("BOWL " + myMatches + ":" + oppMatches, client.getUser(), "" + myScore(), peerName, "" + oppScore(), 64f);
}
