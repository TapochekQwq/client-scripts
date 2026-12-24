// Connect Four - a Raven B4 script minigame
// Press K while looking at open space to place the board.
// Aim at a column and middle click to drop, or press 1-7.

double startX = 0, startY = 0, startZ = 0;
boolean isSpawned = false;

double dirX = 0, dirZ = 1;
double perpX = 1, perpZ = 0;
double boardDist = 5.0;

final int COLS = 7;
final int ROWS = 6;
final double CELL = 0.5;
final double BOARD_W = COLS * CELL;
final double BOARD_H = ROWS * CELL;
final double BOARD_BOTTOM = 0.42;
final double BOARD_CY = BOARD_BOTTOM + BOARD_H * 0.5;

int[][] board = new int[COLS][ROWS];
int turn = 1;
int selectedCol = 3;

final int CF_PLAY = 0;
final int CF_OVER = 1;
int gameState = CF_PLAY;

boolean falling = false;
int fallCol = 0;
int fallRow = 0;
int fallOwner = 0;
double fallLocalY = 0;
double fallVel = 0;
int botDelay = 0;

int playerWins = 0;
int botWins = 0;
int drawCount = 0;
int roundWinner = 0;

int[][] winLine = new int[4][2];
int winLineCount = 0;

String botLevel = "Normal";
int aiDepth = 4;
boolean silent = false;

String banner = "";
int bannerColor = 0xFFFFFF;
long bannerUntil = 0;

double[][] sparks = new double[80][9];

void onLoad() {
    modules.registerSlider("Mode", "", 2, new String[]{"Bot", "Host", "Guest"});
    modules.registerSlider("Spawn Key", "", 0, new String[]{"U", "K", "N", "G", "J", "L"});
    modules.registerSlider("Board Distance", " blocks", 5.0, 4.0, 6.5, 0.5);
    modules.registerSlider("Bot Level", "", 1, new String[]{"light", "normal", "high"});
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
            client.print(util.color("&7[&bCONNECT4&7] &fBoard packed up."));
        } else {
            if (netModeIs("Guest")) netAskHost();
            else spawnBoard();
        }
        return;
    }

    if (gameState == CF_OVER && keyName.equalsIgnoreCase("R")) {
        userRestart();
        return;
    }

    if (!isSpawned || gameState != CF_PLAY || turn != 1 || falling) return;
    if (keyName.length() == 1 && keyName.charAt(0) >= '1' && keyName.charAt(0) <= '7') {
        selectedCol = keyName.charAt(0) - '1';
        tryDrop(selectedCol);
    }
}

boolean onMouse(int button, boolean state, int mouseX, int mouseY) {
    return true;
}

void spawnBoard() {
    Entity player = client.getPlayer();
    if (player == null) return;

    boardDist = modules.getSlider(getScriptName(), "Board Distance");
    botLevel = modules.getSliderString(getScriptName(), "Bot Level");
    aiDepth = botLevel.equals("light") ? 2 : (botLevel.equals("high") ? 5 : 4);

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
        client.print(util.color("&7[&bCONNECT4&7] &cNot enough clear space for the board."));
        return;
    }

    startX = ox;
    startY = oy;
    startZ = oz;
    netBeginSpawn();
    isSpawned = true;
    playerWins = 0;
    botWins = 0;
    drawCount = 0;
    startRound();
    netAfterSpawn(boardDist);

    client.print(util.color("&8&m--------------------------------"));
    client.print(util.color("&b&lCONNECT FOUR &7- " + (netRole == 0 ? "you vs the bot" : "multiplayer")));
    client.print(util.color("&7Aim at a column &fthen middle click to drop"));
    client.print(util.color("&7Or press &b1-7 &7to drop in that column"));
    client.print(util.color("&7First to connect four wins the round."));
    client.print(util.color("&7Press &b" + modules.getSliderString(getScriptName(), "Spawn Key") + " &7again to pack up."));
}

boolean checkSpace(double ox, double oy, double oz) {
    int blockers = 0;
    int samples = 0;

    for (double v = boardDist - 0.3; v <= boardDist + 0.7; v += 0.25) {
        for (double u = -2.0; u <= 2.0; u += 0.4) {
            for (double h = 0.0; h <= 3.6; h += 0.5) {
                int wx = (int) Math.floor(ox + u * perpX + v * dirX);
                int wz = (int) Math.floor(oz + u * perpZ + v * dirZ);
                Block b = world.getBlockAt(wx, (int) Math.floor(oy + h), wz);
                samples++;
                if (b != null && !isSoft(b.name)) blockers++;
            }
        }
    }

    for (double v = 1.0; v <= boardDist - 0.5; v += 0.5) {
        int wx = (int) Math.floor(ox + v * dirX);
        int wz = (int) Math.floor(oz + v * dirZ);
        for (double h = 0.5; h <= 2.8; h += 0.5) {
            Block b = world.getBlockAt(wx, (int) Math.floor(oy + h), wz);
            if (b != null && !isSoft(b.name)) blockers += 3;
        }
    }

    return samples > 0 && blockers <= samples * 0.12;
}

boolean isSoft(String name) {
    if (name == null) return true;
    return name.contains("air") || name.contains("tallgrass") || name.contains("flower")
        || name.contains("snow") || name.contains("carpet");
}

void startRound() {
    botLevel = modules.getSliderString(getScriptName(), "Bot Level");
    aiDepth = botLevel.equals("light") ? 2 : (botLevel.equals("high") ? 5 : 4);

    board = new int[COLS][ROWS];
    turn = netRole == 2 ? 2 : 1;
    selectedCol = 3;
    gameState = CF_PLAY;
    roundWinner = 0;
    falling = false;
    botDelay = 0;
    winLineCount = 0;
    banner = "";
    bannerUntil = 0;
    fallVel = 0;
    sparks = new double[80][9];
}

void onPreUpdate() {
    netFlush();
    netEvents();
    if (!isSpawned) return;
    Entity player = client.getPlayer();
    if (player == null) return;

    boolean guiOpen = !client.getScreen().equals("");
    updateSelection(player);

    boolean middleDown = keybinds.isMouseDown(2);
    if (!guiOpen && middleDown && !wasMiddleDown) {
        if (gameState == CF_OVER) {
            userRestart();
        } else if (gameState == CF_PLAY && turn == 1 && !falling) {
            tryDrop(selectedCol);
        }
    }
    wasMiddleDown = middleDown;

    if (falling) {
        stepFall();
    } else if (gameState == CF_PLAY && turn == 2) {
        if (netRole == 0) {
            if (botDelay > 0) {
                botDelay--;
            } else {
                int col = chooseBotColumn(aiDepth);
                if (col >= 0) tryDrop(col);
            }
        } else if (!netMoves.isEmpty()) {
            tryDrop(netMoves.remove(0));
        }
    }

    updateSparks();
}

boolean wasMiddleDown = false;

void updateSelection(Entity player) {
    double yaw = Math.toRadians(render.getRotations()[0]);
    double pitch = Math.toRadians(render.getRotations()[1]);
    double dx = -Math.sin(yaw) * Math.cos(pitch);
    double dy = -Math.sin(pitch);
    double dz = Math.cos(yaw) * Math.cos(pitch);

    Vec3 eye = player.getPosition().offset(0, player.getEyeHeight(), 0);
    double cx = startX + dirX * boardDist;
    double cz = startZ + dirZ * boardDist;
    double eyeV = (eye.x - startX) * dirX + (eye.z - startZ) * dirZ;
    double forward = dx * dirX + dz * dirZ;
    if (forward <= 0.05 || eyeV >= boardDist - 0.2) return;

    double eyeU = (eye.x - cx) * perpX + (eye.z - cz) * perpZ;
    double t = (boardDist - eyeV) / forward;
    if (t > 0 && t < 20) {
        double u = eyeU + (dx * perpX + dz * perpZ) * t;
        double hitY = eye.y + dy * t - (startY + BOARD_CY);
        if (Math.abs(u) <= BOARD_W * 0.5 + 0.35 && Math.abs(hitY) <= BOARD_H * 0.5 + 0.6) {
            int col = (int) Math.floor((u + BOARD_W * 0.5) / CELL);
            selectedCol = col < 0 ? 0 : (col >= COLS ? COLS - 1 : col);
        }
    }
}

void tryDrop(int col) {
    if (gameState != CF_PLAY || falling) return;
    int row = dropRow(col);
    if (row < 0) {
        if (turn == 1) showBanner("COLUMN FULL", 0xFF6B6B);
        if (!silent) client.playSound("random.fizz", 0.4f, 1.6f);
        return;
    }
    if (netRole != 0 && turn == 1) {
        if (peerID == -1) { showBanner("WAITING FOR OPPONENT", 0xFF6B6B); return; }
        netSend("MV", "" + col);
    }
    startFall(col, row, turn);
}

int dropRow(int col) {
    if (col < 0 || col >= COLS) return -1;
    for (int r = 0; r < ROWS; r++) {
        if (board[col][r] == 0) return r;
    }
    return -1;
}

void startFall(int col, int row, int owner) {
    falling = true;
    fallCol = col;
    fallRow = row;
    fallOwner = owner;
    fallLocalY = BOARD_H + 0.75;
    fallVel = 0;
    if (!silent) client.playSound("random.click", 0.45f, 1.1f);
}

void stepFall() {
    fallVel += 0.060;
    fallLocalY -= fallVel;
    double target = (fallRow + 0.5) * CELL;
    if (fallLocalY > target) return;

    fallLocalY = target;
    falling = false;
    board[fallCol][fallRow] = fallOwner;
    if (!silent) client.playSound("random.successful_hit", 0.55f, 0.85f);

    if (hasFour(fallOwner)) {
        collectWinLine(fallOwner);
        endRound(fallOwner);
        return;
    }
    if (isFull()) {
        endRound(0);
        return;
    }

    turn = 3 - fallOwner;
    if (turn == 2) {
        botDelay = botLevel.equals("light") ? 26 : (botLevel.equals("high") ? 10 : 18);
    }
}

void endRound(int winner) {
    tally(winner);
    gameState = CF_OVER;
    roundWinner = winner;
    if (!silent) {
        if (winner == 1) client.playSound("random.levelup", 1.0f, 1.1f);
        else if (winner == 2) client.playSound("random.pop", 0.8f, 0.75f);
        else client.playSound("random.orb", 0.8f, 0.9f);
    }
    spawnSparks(
        startX + dirX * boardDist,
        startY + BOARD_BOTTOM + BOARD_H + 0.35,
        startZ + dirZ * boardDist,
        56);
}

boolean hasFour(int player) {
    for (int c = 0; c < COLS; c++) {
        for (int r = 0; r < ROWS; r++) {
            if (board[c][r] != player) continue;
            if (countDir(c, r, 1, 0, player) >= 4) return true;
            if (countDir(c, r, 0, 1, player) >= 4) return true;
            if (countDir(c, r, 1, 1, player) >= 4) return true;
            if (countDir(c, r, 1, -1, player) >= 4) return true;
        }
    }
    return false;
}

int countDir(int c, int r, int dc, int dr, int player) {
    int n = 0;
    while (c >= 0 && c < COLS && r >= 0 && r < ROWS && board[c][r] == player) {
        n++;
        c += dc;
        r += dr;
    }
    return n;
}

void collectWinLine(int player) {
    int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
    for (int c = 0; c < COLS; c++) {
        for (int r = 0; r < ROWS; r++) {
            if (board[c][r] != player) continue;
            for (int d = 0; d < 4; d++) {
                int dc = dirs[d][0], dr = dirs[d][1];
                if (c - dc >= 0 && c - dc < COLS && r - dr >= 0 && r - dr < ROWS
                    && board[c - dc][r - dr] == player) continue;
                int count = countDir(c, r, dc, dr, player);
                if (count >= 4) {
                    for (int i = 0; i < 4; i++) {
                        winLine[i][0] = c + dc * i;
                        winLine[i][1] = r + dr * i;
                    }
                    winLineCount = 4;
                    return;
                }
            }
        }
    }
}

boolean isFull() {
    for (int c = 0; c < COLS; c++) {
        if (dropRow(c) >= 0) return false;
    }
    return true;
}

void showBanner(String text, int color) {
    banner = text;
    bannerColor = color;
    bannerUntil = silent ? 0 : client.time() + 2200;
}

int chooseBotColumn(int depth) {
    int[] order = {3, 2, 4, 1, 5, 0, 6};
    int bestCol = -1;
    int bestScore = -99999999;

    for (int i = 0; i < order.length; i++) {
        int col = order[i];
        int row = dropRow(col);
        if (row < 0) continue;
        board[col][row] = 2;
        int score = minimax(depth - 1, false, -99999999, 99999999);
        board[col][row] = 0;
        if (score > bestScore) {
            bestScore = score;
            bestCol = col;
        }
    }
    return bestCol;
}

int minimax(int depth, boolean maximizing, int alpha, int beta) {
    if (hasFour(2)) return 1000000 + depth;
    if (hasFour(1)) return -1000000 - depth;
    if (depth <= 0 || isFull()) return evaluateBoard();

    int[] order = {3, 2, 4, 1, 5, 0, 6};
    if (maximizing) {
        int best = -99999999;
        for (int i = 0; i < order.length; i++) {
            int col = order[i];
            int row = dropRow(col);
            if (row < 0) continue;
            board[col][row] = 2;
            int score = minimax(depth - 1, false, alpha, beta);
            board[col][row] = 0;
            if (score > best) best = score;
            if (best > alpha) alpha = best;
            if (beta <= alpha) break;
        }
        return best;
    } else {
        int best = 99999999;
        for (int i = 0; i < order.length; i++) {
            int col = order[i];
            int row = dropRow(col);
            if (row < 0) continue;
            board[col][row] = 1;
            int score = minimax(depth - 1, true, alpha, beta);
            board[col][row] = 0;
            if (score < best) best = score;
            if (best < beta) beta = best;
            if (beta <= alpha) break;
        }
        return best;
    }
}

int evaluateBoard() {
    int score = 0;
    int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
    for (int c = 0; c < COLS; c++) {
        for (int r = 0; r < ROWS; r++) {
            if (board[c][r] == 2) score += 3;
            else if (board[c][r] == 1) score -= 3;
        }
    }
    for (int c = 0; c < COLS; c++) {
        for (int r = 0; r < ROWS; r++) {
            for (int d = 0; d < 4; d++) {
                int dc = dirs[d][0], dr = dirs[d][1];
                int ec = c + dc * 3, er = r + dr * 3;
                if (ec < 0 || ec >= COLS || er < 0 || er >= ROWS) continue;
                int p1 = 0, p2 = 0;
                for (int i = 0; i < 4; i++) {
                    int v = board[c + dc * i][r + dr * i];
                    if (v == 1) p1++;
                    else if (v == 2) p2++;
                }
                if (p1 > 0 && p2 > 0) continue;
                if (p1 == 3) score -= 90;
                else if (p1 == 2) score -= 8;
                else if (p2 == 3) score += 100;
                else if (p2 == 2) score += 10;
            }
        }
    }
    return score;
}

void spawnSparks(double cx, double cy, double cz, int count) {
    int spawned = 0;
    for (int i = 0; i < sparks.length && spawned < count; i++) {
        if (sparks[i][0] == 1) continue;
        sparks[i][0] = 1;
        sparks[i][1] = cx + (Math.random() - 0.5) * 2.8;
        sparks[i][2] = cy;
        sparks[i][3] = cz;
        sparks[i][4] = (Math.random() - 0.5) * 0.12;
        sparks[i][5] = 0.05 + Math.random() * 0.13;
        sparks[i][6] = (Math.random() - 0.5) * 0.10;
        sparks[i][7] = 0;
        sparks[i][8] = 26 + Math.random() * 24;
        spawned++;
    }
}

void updateSparks() {
    for (int i = 0; i < sparks.length; i++) {
        if (sparks[i][0] == 0) continue;
        sparks[i][1] += sparks[i][4];
        sparks[i][2] += sparks[i][5];
        sparks[i][3] += sparks[i][6];
        sparks[i][5] -= 0.011;
        sparks[i][7]++;
        if (sparks[i][7] >= sparks[i][8]) sparks[i][0] = 0;
    }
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

    drawBoard();
    drawDiscs();
    drawWinLine();
    drawSparks(partialTicks);

    gl.enable(2884);
    gl.texture2d(true);
    gl.enableItemLighting(false);
    gl.pop();
}

double boardWorldX(double u, double vOff) {
    return startX + dirX * (boardDist + vOff) + perpX * u;
}

double boardWorldZ(double u, double vOff) {
    return startZ + dirZ * (boardDist + vOff) + perpZ * u;
}

double colU(int col) {
    return -BOARD_W * 0.5 + (col + 0.5) * CELL;
}

double rowY(int row) {
    return -BOARD_H * 0.5 + (row + 0.5) * CELL;
}

void drawBoard() {
    drawBoardBox(-1.95, 0.06, 1.95, 0.20, -1.62, 1.62, 95, 55, 30, 255);
    drawBoardBox(-1.92, 0.02, 1.92, 0.06, 1.57, 1.64, 215, 165, 95, 255);
    drawBoardBox(-1.92, 0.02, 1.92, 0.06, -1.64, -1.57, 215, 165, 95, 255);
    drawBoardBox(-1.96, 0.02, -1.89, 0.06, -1.6, 1.6, 215, 165, 95, 255);
    drawBoardBox(1.89, 0.02, 1.96, 0.06, -1.6, 1.6, 215, 165, 95, 255);

    drawBoardBox(-1.42, 0.20, -1.28, 0.30, -1.92, -1.5, 75, 48, 28, 255);
    drawBoardBox(1.28, 0.20, 1.42, 0.30, -1.92, -1.5, 75, 48, 28, 255);
    drawBoardBox(-1.55, 0.20, 1.55, 0.34, -1.92, -1.84, 65, 42, 25, 255);

    drawBoardQuad(-1.75, -1.5, 1.75, 1.5, 0.0, 20, 100, 50, 255);
    for (int c = 0; c < COLS; c++) {
        for (int r = 0; r < ROWS; r++) {
            double u = colU(c);
            double y = rowY(r);
            drawBoardFlatCircle(u, y, -0.003, 0.226, 8, 12, 9, 255, 24);
            drawBoardRing(u, y, -0.004, 0.207, 0.232, 200, 190, 160, 220, 24);
        }
    }
}

void drawDiscs() {
    for (int c = 0; c < COLS; c++) {
        for (int r = 0; r < ROWS; r++) {
            if (board[c][r] == 0) continue;
            drawDisc(colU(c), rowY(r), board[c][r] == 1 ? 1 : 2, 1.0);
        }
    }

    if (falling) {
        double u = colU(fallCol);
        double y = -BOARD_H * 0.5 + fallLocalY;
        drawDisc(u, y, fallOwner, 1.0);
        drawBoardRing(u, y, -0.20, 0.24, 0.30,
            fallOwner == 1 ? 255 : 255, fallOwner == 1 ? 120 : 230, fallOwner == 1 ? 100 : 130, 55, 24);
    }

    if (gameState == CF_PLAY && turn == 1 && !falling) {
        double u = colU(selectedCol);
        drawBoardQuad(u - CELL * 0.46, -BOARD_H * 0.5, u + CELL * 0.46, BOARD_H * 0.5,
            -0.014, 255, 210, 90, 28);
        drawBoardTri(u - 0.13, 1.78, u + 0.13, 1.78, u, 1.58, -0.016, 255, 210, 90, 235);
    }
}

void drawDisc(double u, double y, int owner, double alpha) {
    int r = owner == 1 ? 226 : 245;
    int g = owner == 1 ? 68 : 205;
    int b = owner == 1 ? 58 : 70;
    int a = (int)(255 * alpha);
    double back = -0.020;
    double front = -0.125;
    int segments = 22;

    gl.begin(7);
    for (int i = 0; i < segments; i++) {
        double a0 = Math.PI * 2.0 * i / segments;
        double a1 = Math.PI * 2.0 * (i + 1) / segments;
        double c0 = Math.cos(a0), s0 = Math.sin(a0);
        double c1 = Math.cos(a1), s1 = Math.sin(a1);
        double sh0 = 0.62 + 0.38 * Math.max(0.0, Math.cos(a0 - 0.7));
        double sh1 = 0.62 + 0.38 * Math.max(0.0, Math.cos(a1 - 0.7));
        gl.color(clamp255(r * sh0), clamp255(g * sh0), clamp255(b * sh0), a);
        gl.vertex3(boardWorldX(u + c0 * 0.215, back), startY + BOARD_CY + y + s0 * 0.215,
            boardWorldZ(u + c0 * 0.215, back));
        gl.color(clamp255(r * sh1), clamp255(g * sh1), clamp255(b * sh1), a);
        gl.vertex3(boardWorldX(u + c1 * 0.215, back), startY + BOARD_CY + y + s1 * 0.215,
            boardWorldZ(u + c1 * 0.215, back));
        gl.color(clamp255(r * sh1), clamp255(g * sh1), clamp255(b * sh1), a);
        gl.vertex3(boardWorldX(u + c1 * 0.215, front), startY + BOARD_CY + y + s1 * 0.215,
            boardWorldZ(u + c1 * 0.215, front));
        gl.color(clamp255(r * sh0), clamp255(g * sh0), clamp255(b * sh0), a);
        gl.vertex3(boardWorldX(u + c0 * 0.215, front), startY + BOARD_CY + y + s0 * 0.215,
            boardWorldZ(u + c0 * 0.215, front));
    }
    gl.end();

    drawBoardFlatCircle(u, y, front - 0.002, 0.216, r, g, b, a, segments);
    drawBoardFlatCircle(u - 0.06, y + 0.06, front - 0.004, 0.055, 255, 245, 220, 75, 12);
    drawBoardRing(u, y, front - 0.003, 0.196, 0.216,
        clamp255(r * 1.1), clamp255(g * 1.15), clamp255(b * 1.1), 220, segments);

}

void drawWinLine() {
    if (winLineCount < 4) return;
    gl.depthMask(false);
    gl.disable(2929);
    gl.lineWidth(6.0f);
    gl.color(255, 220, 100, 235);
    gl.begin(3);
    for (int i = 0; i < 3; i++) {
        int c0 = winLine[i][0];
        int r0 = winLine[i][1];
        int c1 = winLine[i + 1][0];
        int r1 = winLine[i + 1][1];
        gl.vertex3(boardWorldX(colU(c0), -0.18), startY + BOARD_CY + rowY(r0),
            boardWorldZ(colU(c0), -0.18));
        gl.vertex3(boardWorldX(colU(c1), -0.18), startY + BOARD_CY + rowY(r1),
            boardWorldZ(colU(c1), -0.18));
    }
    gl.end();
    gl.enable(2929);
    gl.depthMask(true);

    for (int i = 0; i < 4; i++) {
        int c = winLine[i][0];
        int r = winLine[i][1];
        drawBoardRing(colU(c), rowY(r), -0.185, 0.235, 0.275, 255, 225, 100, 210, 24);
    }
}

void drawBoardBox(double u0, double v0, double u1, double v1, double y0, double y1,
                  int r, int g, int b, int a) {
    double x1 = boardWorldX(u0, v0);
    double z1 = boardWorldZ(u0, v0);
    double x2 = boardWorldX(u1, v1);
    double z2 = boardWorldZ(u1, v1);
    double x = Math.min(x1, x2);
    double z = Math.min(z1, z2);
    double w = Math.abs(x2 - x1);
    double d = Math.abs(z2 - z1);
    if (w < 0.0005 || d < 0.0005 || Math.abs(y1 - y0) < 0.0005) return;
    drawBox3D(x, startY + BOARD_CY + y0, z, w, y1 - y0, d, r, g, b, a);
}

void drawBoardQuad(double u0, double y0, double u1, double y1, double vOff,
                   int r, int g, int b, int a) {
    double cy = startY + BOARD_CY;
    gl.color(r, g, b, a);
    gl.begin(7);
    gl.vertex3(boardWorldX(u0, vOff), cy + y0, boardWorldZ(u0, vOff));
    gl.vertex3(boardWorldX(u1, vOff), cy + y0, boardWorldZ(u1, vOff));
    gl.vertex3(boardWorldX(u1, vOff), cy + y1, boardWorldZ(u1, vOff));
    gl.vertex3(boardWorldX(u0, vOff), cy + y1, boardWorldZ(u0, vOff));
    gl.end();
}

void drawBoardTri(double u0, double y0, double u1, double y1, double u2, double y2,
                  double vOff, int r, int g, int b, int a) {
    double cy = startY + BOARD_CY;
    gl.color(r, g, b, a);
    gl.begin(4);
    gl.vertex3(boardWorldX(u0, vOff), cy + y0, boardWorldZ(u0, vOff));
    gl.vertex3(boardWorldX(u1, vOff), cy + y1, boardWorldZ(u1, vOff));
    gl.vertex3(boardWorldX(u2, vOff), cy + y2, boardWorldZ(u2, vOff));
    gl.end();
}

void drawBoardFlatCircle(double u, double y, double vOff, double radius,
                         int r, int g, int b, int a, int segments) {
    double cy = startY + BOARD_CY;
    gl.color(r, g, b, a);
    gl.begin(6);
    gl.vertex3(boardWorldX(u, vOff), cy + y, boardWorldZ(u, vOff));
    for (int i = 0; i <= segments; i++) {
        double ang = Math.PI * 2.0 * i / segments;
        double uu = u + Math.cos(ang) * radius;
        double yy = y + Math.sin(ang) * radius;
        gl.vertex3(boardWorldX(uu, vOff), cy + yy, boardWorldZ(uu, vOff));
    }
    gl.end();
}

void drawBoardRing(double u, double y, double vOff, double inner, double outer,
                   int r, int g, int b, int a, int segments) {
    double cy = startY + BOARD_CY;
    gl.color(r, g, b, a);
    gl.begin(7);
    for (int i = 0; i < segments; i++) {
        double a0 = Math.PI * 2.0 * i / segments;
        double a1 = Math.PI * 2.0 * (i + 1) / segments;
        double c0 = Math.cos(a0), s0 = Math.sin(a0);
        double c1 = Math.cos(a1), s1 = Math.sin(a1);
        gl.vertex3(boardWorldX(u + c0 * outer, vOff), cy + y + s0 * outer, boardWorldZ(u + c0 * outer, vOff));
        gl.vertex3(boardWorldX(u + c1 * outer, vOff), cy + y + s1 * outer, boardWorldZ(u + c1 * outer, vOff));
        gl.vertex3(boardWorldX(u + c1 * inner, vOff), cy + y + s1 * inner, boardWorldZ(u + c1 * inner, vOff));
        gl.vertex3(boardWorldX(u + c0 * inner, vOff), cy + y + s0 * inner, boardWorldZ(u + c0 * inner, vOff));
    }
    gl.end();
}

void drawSparks(float partialTicks) {
    if (client.getPlayer() == null) return;
    float viewerYaw = client.getPlayer().getYaw();
    float viewerPitch = client.getPlayer().getPitch();

    gl.depthMask(false);
    for (int i = 0; i < sparks.length; i++) {
        if (sparks[i][0] == 0) continue;
        double life = sparks[i][7] / sparks[i][8];
        int alpha = (int)(255 * (1.0 - life));
        if (alpha <= 4) continue;
        boolean playerWon = roundWinner == 1;
        int r = playerWon ? 120 : 255;
        int g = playerWon ? 240 : 105;
        int b = playerWon ? 140 : 105;
        double size = 0.045 * (1.0 - life * 0.4);

        gl.push();
        gl.translate(sparks[i][1], sparks[i][2], sparks[i][3]);
        gl.rotate(180.0f - viewerYaw, 0.0, 1.0, 0.0);
        gl.rotate(-viewerPitch, 1.0, 0.0, 0.0);
        gl.color(r, g, b, alpha);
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

    if (gameState == CF_OVER) {
        drawResult(sx, sy);
        return;
    }

    if (turn == 1 && !falling) {
        drawCenteredText("your turn", sx, sy + 22.0f, 0.95f, 0xFFFFFF);
        drawCenteredText("middle click to drop  |  column " + (selectedCol + 1),
            sx, sy + 39.0f, 0.62f, 0xAAAAAA);
    } else if (turn == 2 && !falling) {
        drawCenteredText(waitText(), sx, sy + 24.0f, 0.80f, 0xDDDDDD);
    }
}

void drawResult(float sx, float sy) {
    String text = roundWinner == 1 ? "victory" : (roundWinner == 2 ? "you are loser" : "draw");
    int color = roundWinner == 1 ? 0x55FF55 : (roundWinner == 2 ? 0xFF5555 : 0xFFFF55);
    drawCenteredText(text, sx, sy - 22.0f, 2.8f, color);
    drawCenteredText("middle click to play again", sx, sy + 36.0f, 0.68f, 0xCCCCCC);
    drawCenteredText("U to pack up", sx, sy + 50.0f, 0.52f, 0x888888);
}

void drawTopPanel(float sx, float sy) {
    float x0 = sx - 170.0f;
    float y0 = 8.0f;
    float w = 340.0f;
    float h = 52.0f;

    render.roundedRect(x0 - 3.0f, y0 - 3.0f, x0 + w + 3.0f, y0 + h + 3.0f, 8.0f, 0x66000000);
    render.roundedRect(x0, y0, x0 + w, y0 + h, 7.0f, 0xE80A1424);
    render.rect(x0 + 2.0f, y0 + 1.0f, x0 + 60.0f, y0 + 3.0f, 0x88FF6B5A);
    render.rect(x0 + w - 60.0f, y0 + 1.0f, x0 + w - 2.0f, y0 + 3.0f, 0x88FFD166);

    drawCenteredText("YOU", x0 + 56.0f, y0 + 5.0f, 0.55f, 0xFF8A7A);
    drawCenteredText("" + playerWins, x0 + 56.0f, y0 + 15.0f, 1.7f, 0xFFFFFF);
    drawCenteredText(opp("BOT"), x0 + 284.0f, y0 + 5.0f, 0.55f, 0xFFD166);
    drawCenteredText("" + botWins, x0 + 284.0f, y0 + 15.0f, 1.7f, 0xFFFFFF);

    drawCenteredText("DRAWS " + drawCount, sx, y0 + 5.0f, 0.50f, 0x8FA6B8);
    String state = gameState == CF_OVER ? "ROUND OVER" : (turn == 1 ? "YOUR TURN" : opp("BOT") + " TURN");
    drawCenteredText(state, sx, y0 + 19.0f, 0.58f, turn == 1 ? 0x7FE7FF : 0xFFD166);
    drawCenteredText("COLUMN " + (selectedCol + 1), sx, y0 + 32.0f, 0.62f, 0xFFFFFF);

    if (gameState == CF_OVER) {
        drawCenteredText("CLICK FOR NEXT ROUND", sx, y0 + h + 5.0f, 0.58f, 0x9FB3C8);
    } else {
        drawCenteredText("CONNECT FOUR", sx, y0 + h + 5.0f, 0.58f, 0x9FB3C8);
    }
}

void drawBanner(float sx, float sy) {
    float scale = 2.0f;
    float tw = render.getFontWidth(banner) * scale;
    float top = sy - 92.0f;
    if (top < 64.0f) top = 64.0f;
    render.roundedRect(sx - tw * 0.5f - 12.0f, top - 4.0f,
        sx + tw * 0.5f + 12.0f, top + 28.0f, 7.0f, 0x77000000);
    render.text(banner, sx - tw * 0.5f, top, scale, bannerColor, true);
}

void drawSummary(float sx, float sy) {
    float w = 304.0f;
    float h = 182.0f;
    float x0 = sx - w * 0.5f;
    float y0 = sy - h * 0.5f + 10.0f;
    boolean playerWon = winLineCount == 4 && board[winLine[0][0]][winLine[0][1]] == 1;
    boolean draw = winLineCount == 0;

    render.roundedRect(x0 - 4.0f, y0 - 4.0f, x0 + w + 4.0f, y0 + h + 4.0f, 12.0f, 0x88000000);
    render.roundedRect(x0, y0, x0 + w, y0 + h, 10.0f, 0xEF0A1424);
    render.rect(x0 + 2.0f, y0 + 1.0f, x0 + w - 2.0f, y0 + 3.0f,
        draw ? 0x88FFD166 : (playerWon ? 0x887FE7FF : 0x88FF6B6B));

    drawCenteredText(draw ? "DRAW" : (playerWon ? "YOU WIN!" : opp("BOT") + " WINS"),
        sx, y0 + 15.0f, 1.55f, draw ? 0xFFD166 : (playerWon ? 0x7FE7FF : 0xFF6B6B));
    drawCenteredText(playerWins + "  -  " + botWins, sx, y0 + 48.0f, 2.2f, 0xFFFFFF);
    drawCenteredText("ROUND SCORE", sx, y0 + 85.0f, 0.60f, 0x9FB3C8);
    drawCenteredText("DRAWS " + drawCount + "  |  " + botLevel.toUpperCase(),
        sx, y0 + 101.0f, 0.58f, 0x9FB3C8);

    render.rect(x0 + 22.0f, y0 + 120.0f, x0 + w - 22.0f, y0 + 121.0f, 0x3300E5FF);
    drawCenteredText("MIDDLE CLICK FOR NEXT ROUND", sx, y0 + 133.0f, 0.66f, 0xFFFFFF);
    drawCenteredText("R = RESET SCORE  |  SPAWN KEY = PACK UP", sx, y0 + 150.0f, 0.48f, 0x8FA6B8);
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
    netQueue.add("/pc !C4 " + cmd + " " + myID + " " + args + " " + (client.time() % 100000L));
}

void netFlush() {
    if (netQueue.isEmpty() || client.time() - netLastSend < 1000L) return;
    netLastSend = client.time();
    client.chat(netQueue.remove(0));
}

void netLeave() {
    netQueue.clear();
    if (netRole != 0 && isSpawned) client.chat("/pc !C4 RM " + myID + " " + (client.time() % 100000L));
    netRole = 0;
    peerID = -1;
}

void netMsg(String text) {
    client.print(util.color("&7[&bCONNECT4&7] &f" + text));
}

// The command is located by its tag, so any party chat format works.
boolean onChat(String message, int type) {
    String clean = util.strip(message);
    int at = clean.indexOf("!C4 ");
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
    client.chat("/pc !C4 HI " + myID + " " + (client.time() % 100000L));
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

ArrayList<Integer> netMoves = new ArrayList<>();
int myWins = 0, oppWins = 0, ties = 0;

String opp(String bot) {
    return netRole == 0 ? bot : peerName;
}

String waitText() {
    if (netRole == 0) return "bot is thinking...";
    return peerID == -1 ? "waiting for an opponent..." : "waiting for " + peerName + "...";
}

void netNewSession() {
    netMoves.clear();
}

void resetStats() {
    myWins = 0;
    oppWins = 0;
    ties = 0;
}

void tally(int winner) {
    if (winner == 1) myWins++;
    else if (winner == 2) oppWins++;
    else ties++;
}

void netPanel() {
    drawPanel("WINS" + (ties > 0 ? " (" + ties + " draw)" : ""), client.getUser(), "" + myWins,
        opp("Bot"), "" + oppWins, 34f);
}

void userRestart() {
    if (netRole != 0) netRestart();
    startRound();
}

// A remote restart waits until our own board has finished the round.
void netEvents() {
    if (netRole != 0 && pendingRound > netRound && gameState == CF_OVER) {
        netRound = pendingRound;
        startRound();
    }
}

void netData(String cmd, String[] a) {
    if (cmd.equals("MV")) netMoves.add(Integer.parseInt(a[3]));
    else if (cmd.equals("RS")) pendingRound = Integer.parseInt(a[3]);
}

void netStart(double size) {
    boardDist = size;
    playerWins = 0;
    botWins = 0;
    drawCount = 0;
    startRound();
}
