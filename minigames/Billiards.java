double startX = 0, startY = 0, startZ = 0;
boolean isSpawned = false;

double tW = 10.0, tL = 20.0; 
double inW = 0.5, outW = 0.4, cH = 0.35; 
double tH = 0.6; 

double r = 0.70; 
double gap = 0.8; 
double bRadius = 0.23; 

double[][] balls; 
double[][] confetti; 

int gameState = 0; 
double chargePower = 0;
double smoothCharge = 0; 

boolean wasMiddleDown = false;
boolean wasJumpDown = false;
boolean wasSneakDown = false;
int lockedSlot = -1;

boolean myTurn = true;
int myID = -1;
boolean isHost = false;

double hitX = 0, hitZ = 0;
boolean placementValid = false;

boolean pocketedRegular = false;
boolean pocketedCue = false;
boolean pocketedEight = false;

boolean turnIsHost = true;
int botTimer = 0;

String winMessage = "";
long winMessageUntil = 0;

String myName = "";
String hostName = "";
String guestName = "";

String spawnKey = "U";

void onLoad() {
    modules.registerSlider("Mode", "", 3, new String[]{"Singleplayer", "Bots", "Multiplayer (Host)", "Multiplayer (Guest)"});
    modules.registerSlider("Bot Intelligence", "", 1, new String[]{"light", "normal", "high"});
    modules.registerSlider("Table Length", " blocks", 20.0, 5.0, 25.0, 1.0);
    modules.registerSlider("Table Width", " blocks", 10.0, 5.0, 20.0, 1.0);
}

void onEnable() {
    if (myID == -1) {
        myID = util.randomInt(100000, 999999);
    }
    myName = client.getUser();
    isSpawned = false;
}

void onDisable() {
    if (isSpawned && isMultiplayer()) {
        client.chat("/pc !BLD_RM " + myID + " " + (isHost ? "1" : "0"));
    }
    isSpawned = false;
    confetti = null;
}

boolean isMultiplayer() {
    return modules.getSliderString(getScriptName(), "Mode").startsWith("Multiplayer");
}

boolean isHostMode() {
    return modules.getSliderString(getScriptName(), "Mode").equals("Multiplayer (Host)");
}

boolean isGuestMode() {
    return modules.getSliderString(getScriptName(), "Mode").equals("Multiplayer (Guest)");
}

boolean isSingleplayer() {
    return modules.getSliderString(getScriptName(), "Mode").equals("Singleplayer");
}

boolean isBotMode() {
    return modules.getSliderString(getScriptName(), "Mode").equals("Bots");
}

void onKey(String keyName, int keyCode, boolean state, boolean inGui) {
    if (state && !inGui && keyName.equalsIgnoreCase(spawnKey)) {
        if (isGuestMode()) {
            client.print(util.color("&7[&dBLD&7] &fLooking for the host's table..."));
            client.chat("/pc !BLD_HI " + myID + " " + (client.time() % 100000L));
            return;
        }

        Entity player = client.getPlayer();
        if (player != null) {
            tL = modules.getSlider(getScriptName(), "Table Length");
            tW = modules.getSlider(getScriptName(), "Table Width");

            Vec3 pos = player.getPosition();
            double tempX = Math.floor(pos.x);
            double tempY = Math.floor(pos.y);
            double tempZ = Math.floor(pos.z);
            
            if (!checkCollision(tempX, tempY, tempZ)) {
                client.print(util.color("&7[&dBLD&7] &cNot enough space!"));
                return; 
            }

            startX = tempX; startY = tempY; startZ = tempZ;

            if (isSingleplayer()) {
                isHost = true;
                hostName = myName;
                guestName = "";
                myTurn = true;
            } else if (isBotMode()) {
                isHost = true;
                hostName = myName;
                guestName = modules.getSliderString(getScriptName(), "Bot Intelligence") + " (Bot)";
                myTurn = true;
            } else if (isHostMode()) {
                isHost = true;
                hostName = myName;
                guestName = "Guest";
                myTurn = true;
            }
            
            spawnTable(startX, startY, startZ);

            if (isHostMode()) {
                client.chat("/pc !BLD_SP " + myID + " " + startX + " " + startY + " " + startZ + " " + myName + " " + tW + " " + tL);
            }
        }
        return;
    }

    if (state && !inGui && gameState == 1 && lockedSlot != -1 && keyName.length() == 1) {
        char c = keyName.charAt(0);
        if (c >= '1' && c <= '9') lockedSlot = c - '1'; 
    }
}

boolean onPacketSent(CPacket packet) {
    if (packet instanceof C01) {
        C01 c01 = (C01) packet;
        if (c01.message.startsWith("!")) {
            if (c01.message.toLowerCase().startsWith("!bld spawn ")) {
                String[] parts = c01.message.split(" ");
                if (parts.length >= 3) {
                    spawnKey = parts[2].toUpperCase();
                    client.print(util.color("&7[&dBLD&7] &fSpawn keybind set to: &d" + spawnKey));
                }
            } else {
                client.print(util.color("&7[&dBLD&7] &cFailsafe triggered! Message was not sent into the chat!"));
            }
            return false;
        }
    }
    return true;
}

boolean onChat(String msg, int type) {
    if (!isMultiplayer()) return true;

    String clean = util.strip(msg);

    if (clean.contains("!BLD_")) {
        try {
            String commandBlock = clean.substring(clean.indexOf("!BLD_"));
            String[] args = commandBlock.split(" ");

            if (args.length < 2) return true;
            
            int msgID = Integer.parseInt(args[1]);
            
            if (msgID == myID) {
                return false; 
            }

            if (args[0].equals("!BLD_HI")) {
                if (isHostMode() && isSpawned && guestName.equals("Guest")) {
                    client.chat("/pc !BLD_SP " + myID + " " + startX + " " + startY + " " + startZ + " " + myName + " " + tW + " " + tL);
                }
                return false;
            }

            if (args[0].equals("!BLD_RM")) {
                isSpawned = false;
                if (args.length > 2 && args[2].equals("0")) {
                    client.print(util.color("&7[&dBLD&7] &f" + guestName + " turned off the module"));
                } else {
                    client.print(util.color("&7[&dBLD&7] &f" + hostName + " turned off the module"));
                }
                return false;
            }

            if (args[0].equals("!BLD_SP")) {
                if (!isGuestMode()) return false;
                
                isHost = false;
                startX = Double.parseDouble(args[2]);
                startY = Double.parseDouble(args[3]);
                startZ = Double.parseDouble(args[4]);
                if (args.length > 5) hostName = args[5];
                if (args.length >= 8) {
                    tW = Double.parseDouble(args[6]);
                    tL = Double.parseDouble(args[7]);
                }
                spawnTable(startX, startY, startZ);
                myTurn = false; 
                guestName = myName;
                client.chat("/pc !BLD_JN " + myID + " " + args[1] + " " + myName);
                return false; 
            }

            if (args[0].equals("!BLD_JN")) {
                if (!isHostMode()) return false;
                
                int targetHost = Integer.parseInt(args[2]);
                if (targetHost == myID) {
                    if (args.length > 3) guestName = args[3];
                    client.print(util.color("&7[&dBLD&7] &f" + guestName + " joined your game!"));
                }
                return false;
            }

            if (args[0].equals("!BLD_SH")) {
                double dx = Double.parseDouble(args[2]);
                double dz = Double.parseDouble(args[3]);
                balls[0][7] = dx;
                balls[0][8] = dz;
                pocketedRegular = false;
                pocketedCue = false; pocketedEight = false;
                gameState = 2; 
                myTurn = true; 
                client.playSound("random.bow", 1.0f, 1.0f);
                return false;
            }

            if (args[0].equals("!BLD_PL")) {
                double px = Double.parseDouble(args[2]);
                double pz = Double.parseDouble(args[3]);
                balls[0][0] = px;
                balls[0][1] = startY + tH + 0.05 + bRadius;
                balls[0][2] = pz;
                balls[0][7] = 0; balls[0][8] = 0; balls[0][9] = 1; balls[0][17] = 0;
                balls[0][10] = px; balls[0][11] = pz;
                gameState = 0;
                return false;
            }

            if (args[0].equals("!BLD_WN")) {
                String wName = args.length > 2 ? args[2] : "Someone";
                winMessage = wName.equals(myName) ? "victory" : "you are loser";
                winMessageUntil = client.time() + 5000;
                isSpawned = false;
                return false;
            }

        } catch (Exception e) {}
    }
    return true;
}

int[] getColorForNum(int num) {
    if (num == 8) return new int[]{30, 30, 30}; 
    int r = 255, g = 255, b = 255;
    if (num == 1) { r = 240; g = 200; b = 20; } 
    else if (num == 2) { r = 20; g = 50; b = 220; } 
    else if (num == 3) { r = 220; g = 20; b = 20; } 
    else if (num == 4) { r = 100; g = 20; b = 150; } 
    else if (num == 5) { r = 255; g = 100; b = 20; } 
    else if (num == 6) { r = 20; g = 150; b = 20; } 
    else if (num == 7) { r = 120; g = 40; b = 20; } 
    return new int[]{r, g, b};
}

void spawnTable(double sX, double sY, double sZ) {
    double tableX = sX + outW + inW;
    double tableZ = sZ + outW + inW;
    double py = sY + tH;
    double ballY = py + 0.05 + bRadius;
    double cX = tableX + (tW/2); 

    pocketedRegular = false;
    pocketedCue = false;
    pocketedEight = false;
    turnIsHost = true;
    winMessage = "";
    winMessageUntil = 0;
    botTimer = 0;
    
    if (isSingleplayer() || isBotMode()) {
        myTurn = true;
    } else {
        myTurn = isHost;
    }

    balls = new double[9][18];
    balls[0] = new double[]{cX, ballY, tableZ + (tL*0.75), 255, 255, 255, 0, 0, 0, 1, cX, tableZ + (tL*0.75), 0, 0, 0, 0, 0, 0};
    
    int[] numbers = {1, 2, 3, 4, 8, 5, 6, 7};
    double d = bRadius * 2.01;
    double rowZ = d * 0.866;
    double startZRack = tableZ + (tL*0.25);
    
    double[][] positions = {
        {0, 0},
        {-0.5, 1}, {0.5, 1},
        {-1, 2}, {0, 2}, {1, 2},
        {-0.5, 3}, {0.5, 3}
    };

    for(int i = 0; i < 8; i++) {
        double bx = cX + positions[i][0] * d;
        double bz = startZRack - positions[i][1] * rowZ;
        int num = numbers[i];
        int[] c = getColorForNum(num);
        balls[i+1] = new double[]{bx, ballY, bz, c[0], c[1], c[2], num, 0, 0, 1, bx, bz, 0, 0, 0, 0, 0, 0};
    }

    confetti = new double[500][16]; 
    isSpawned = true;
    gameState = 0;
}

boolean onMouse(int button, boolean state, int mouseX, int mouseY) {
    if (gameState == 1 && button == -1) {
        if (state) {
            chargePower += 3.0;
            if (chargePower > 100) chargePower = 100;
        } else {
            chargePower -= 3.0;
            if (chargePower < 1) chargePower = 1;
        }
        return false; 
    }
    return true;
}

boolean checkCollision(double x, double y, double z) {
    double bW = tW + (inW*2) + (outW*2), bL = tL + (inW*2) + (outW*2);
    int airFloorCount = 0, blockCount = 0;
    for(int ix = (int)x; ix <= (int)(x+bW); ix += 2) {
        for(int iz = (int)z; iz <= (int)(z+bL); iz += 2) {
            Block floor = world.getBlockAt(ix, (int)y - 1, iz);
            if(floor == null || floor.name.contains("air")) airFloorCount++;
            blockCount++;
        }
    }
    if(airFloorCount > blockCount / 2) return false;
    for(int ix = (int)x; ix <= (int)(x+bW); ix++) {
        for(int iy = (int)y; iy <= (int)(y+1); iy++) {
            for(int iz = (int)z; iz <= (int)(z+bL); iz++) {
                Block b = world.getBlockAt(ix, iy, iz);
                if(b != null && !b.name.contains("air") && !b.name.contains("tallgrass") && !b.name.contains("flower") && !b.name.contains("water")) return false;
            }
        }
    }
    return true;
}

double distPointLine(double px, double pz, double l1x, double l1z, double l2x, double l2z) {
    double l2 = (l2x - l1x)*(l2x - l1x) + (l2z - l1z)*(l2z - l1z);
    if (l2 == 0) return Math.sqrt((px - l1x)*(px - l1x) + (pz - l1z)*(pz - l1z));
    double t = Math.max(0.0, Math.min(1.0, ((px - l1x)*(l2x - l1x) + (pz - l1z)*(l2z - l1z)) / l2));
    double projX = l1x + t * (l2x - l1x);
    double projZ = l1z + t * (l2z - l1z);
    return Math.sqrt((px - projX)*(px - projX) + (pz - projZ)*(pz - projZ));
}

void onPreUpdate() {
    // A result can be set by the simulation and again by chat; count it once.
    if (!winMessage.equals("") && winMessageUntil - countedUntil > 6000) {
        countedUntil = winMessageUntil;
        if (winMessage.equals("victory")) myWins++;
        else if (winMessage.equals("you are loser")) oppWins++;
    }
    if (!isSpawned || balls == null) return;
    boolean guiOpen = !client.getScreen().equals("");
    if (guiOpen) {
        if (gameState == 1) { gameState = 0; chargePower = 0; smoothCharge = 0; lockedSlot = -1; }
    }

    boolean isMiddleDown = keybinds.isMouseDown(2);
    boolean isJumpDown = client.isJump();
    boolean isSneakDown = client.isSneak();
    
    if (gameState == 0 && isBotMode() && !myTurn) {
        botTimer++;
        if (botTimer > 40) {
            int[] validB = new int[9];
            int vC = 0;
            boolean oE = true;
            int eightIdx = -1;
            
            for (int i = 1; i < 9; i++) {
                if (balls[i][17] == 0) {
                    if (balls[i][6] == 8) {
                        eightIdx = i;
                    } else {
                        validB[vC++] = i;
                        oE = false;
                    }
                }
            }
            
            if (oE && eightIdx != -1) validB[vC++] = eightIdx;

            if (vC > 0) {
                String diff = modules.getSliderString(getScriptName(), "Bot Intelligence");
                double cx = balls[0][0], cz = balls[0][2];
                double bestDx = 0, bestDz = 0, force = 0.5;
                
                double tX = startX + outW + inW, tZ = startZ + outW + inW;
                double[][] pcks = {
                    {tX, tZ}, {tX + tW, tZ}, {tX, tZ + tL/2}, 
                    {tX + tW, tZ + tL/2}, {tX, tZ + tL}, {tX + tW, tZ + tL}
                };

                if (diff.equals("light")) {
                    int tIdx = validB[(int)(Math.random() * vC)];
                    double tx = balls[tIdx][0], tz = balls[tIdx][2];
                    int pIdx = (int)(Math.random() * 6);
                    double px = pcks[pIdx][0], pz = pcks[pIdx][1];
                    
                    double dx = px - tx, dz = pz - tz;
                    double dist = Math.sqrt(dx*dx + dz*dz);
                    double gx = tx - (dx/dist)*(bRadius*2);
                    double gz = tz - (dz/dist)*(bRadius*2);
                    
                    bestDx = gx - cx + (Math.random() - 0.5) * 1.5;
                    bestDz = gz - cz + (Math.random() - 0.5) * 1.5;
                    force = 0.4 + Math.random() * 0.6;
                } else {
                    double bestScore = -9999;
                    boolean foundShot = false;
                    
                    for (int v = 0; v < vC; v++) {
                        int i = validB[v];
                        double tx = balls[i][0], tz = balls[i][2];
                        
                        for (int p = 0; p < 6; p++) {
                            double px = pcks[p][0], pz = pcks[p][1];
                            double dx = px - tx, dz = pz - tz;
                            double distTP = Math.sqrt(dx*dx + dz*dz);
                            if (distTP == 0) continue;
                            
                            double dirX = dx/distTP, dirZ = dz/distTP;
                            double gx = tx - dirX * (bRadius * 2.0);
                            double gz = tz - dirZ * (bRadius * 2.0);
                            
                            double cxG = gx - cx, czG = gz - cz;
                            double distCG = Math.sqrt(cxG*cxG + czG*czG);
                            if (distCG == 0) continue;
                            
                            double ctX = tx - cx, ctZ = tz - cz;
                            double distCT = Math.sqrt(ctX*ctX + ctZ*ctZ);
                            double dot = (ctX/distCT) * dirX + (ctZ/distCT) * dirZ;
                            
                            if (dot < -0.2) continue; 
                            
                            boolean blocked = false;
                            for (int j = 1; j < balls.length; j++) {
                                if (j == i || balls[j][9] == 0 || balls[j][17] == 1) continue;
                                double bx = balls[j][0], bz = balls[j][2];
                                if (distPointLine(bx, bz, cx, cz, gx, gz) < bRadius * 2.0) blocked = true;
                                if (distPointLine(bx, bz, tx, tz, px, pz) < bRadius * 2.0) blocked = true;
                            }
                            if (distPointLine(cx, cz, tx, tz, px, pz) < bRadius * 2.0) blocked = true;

                            if (blocked) continue;
                            
                            double score = dot * 10.0 - (distCG + distTP);
                            if (score > bestScore) {
                                bestScore = score;
                                bestDx = cxG;
                                bestDz = czG;
                                force = Math.min(1.0, 0.3 + (distCG + distTP) * 0.04);
                                foundShot = true;
                            }
                        }
                    }
                    
                    if (!foundShot) {
                        int tIdx = validB[0];
                        double minDist = 9999;
                        for(int v=0; v<vC; v++) {
                            int i = validB[v];
                            double d = Math.sqrt(Math.pow(balls[i][0]-cx,2) + Math.pow(balls[i][2]-cz,2));
                            if(d < minDist) { minDist = d; tIdx = i; }
                        }
                        bestDx = balls[tIdx][0] - cx;
                        bestDz = balls[tIdx][2] - cz;
                        force = 0.5;
                    }
                    
                    if (diff.equals("normal")) {
                        bestDx += (Math.random() - 0.5) * 0.15;
                        bestDz += (Math.random() - 0.5) * 0.15;
                        force *= (0.8 + Math.random() * 0.4);
                    }
                }
                
                double len = Math.sqrt(bestDx*bestDx + bestDz*bestDz);
                if (len > 0) { bestDx /= len; bestDz /= len; } else { bestDx = 1; bestDz = 0; }
                
                balls[0][7] = bestDx * force * 1.5;
                balls[0][8] = bestDz * force * 1.5;
                pocketedRegular = false; pocketedCue = false; pocketedEight = false;
                gameState = 2;
                client.playSound("random.bow", 1.0f, 1.0f);
            }
            botTimer = 0;
        }
    } else if (gameState == 3 && isBotMode() && !myTurn) {
        botTimer++;
        if (botTimer > 30) {
            double nx = startX + outW + inW + tW/2;
            double nz = startZ + outW + inW + tL*0.75;
            balls[0][0] = nx; balls[0][1] = startY + tH + 0.05 + bRadius; balls[0][2] = nz;
            balls[0][7] = 0; balls[0][8] = 0; balls[0][9] = 1; balls[0][17] = 0;
            balls[0][10] = nx; balls[0][11] = nz; balls[0][12] = 0; balls[0][13] = 0; balls[0][16] = 0;
            gameState = 0;
            botTimer = 0;
        }
    }

    if (gameState == 3 && myTurn) {
        double pY = Math.toRadians(client.getPlayer().getYaw());
        double pP = Math.toRadians(client.getPlayer().getPitch());
        double dirX = -Math.sin(pY) * Math.cos(pP);
        double dirY = -Math.sin(pP);
        double dirZ = Math.cos(pY) * Math.cos(pP);

        Entity player = client.getPlayer();
        double cpx = player.getPosition().x;
        double cpy = player.getPosition().y + player.getEyeHeight();
        double cpz = player.getPosition().z;

        double planeY = startY + tH + 0.05 + bRadius;
        
        if (dirY < -0.01) {
            double tDist = (planeY - cpy) / dirY;
            hitX = cpx + dirX * tDist;
            hitZ = cpz + dirZ * tDist;
            
            placementValid = true;
            double tableX = startX + outW + inW;
            double tableZ = startZ + outW + inW;
            double minX = tableX + bRadius, maxX = tableX + tW - bRadius;
            double minZ = tableZ + bRadius, maxZ = tableZ + tL - bRadius;
            
            if (hitX < minX || hitX > maxX || hitZ < minZ || hitZ > maxZ) placementValid = false;
            
            if (placementValid) {
                for (int i = 1; i < balls.length; i++) {
                    if (balls[i][9] == 1 && balls[i][17] == 0) {
                        double distSq = (hitX - balls[i][0]) * (hitX - balls[i][0]) + (hitZ - balls[i][2]) * (hitZ - balls[i][2]);
                        if (distSq <= (bRadius * 2.0) * (bRadius * 2.0)) {
                            placementValid = false; break;
                        }
                    }
                }
            }
            
            if (placementValid) {
                double[][] pockets = {
                    {tableX, tableZ}, {tableX + tW, tableZ}, {tableX, tableZ + tL/2}, 
                    {tableX + tW, tableZ + tL/2}, {tableX, tableZ + tL}, {tableX + tW, tableZ + tL}
                };
                for (int p = 0; p < 6; p++) {
                    double pdx = hitX - pockets[p][0], pdz = hitZ - pockets[p][1];
                    if (pdx*pdx + pdz*pdz < (r * 1.0)*(r * 1.0)) { 
                        placementValid = false; break;
                    }
                }
            }
        } else {
            placementValid = false;
        }
    }

    boolean moving = false;
    if (gameState != 3) {
        for (int i = 0; i < balls.length; i++) {
            if (balls[i][9] == 1) {
                if (balls[i][17] == 1 || Math.abs(balls[i][7]) > 0.0005 || Math.abs(balls[i][8]) > 0.0005) {
                    moving = true;
                    break;
                }
            }
        }
    }

    if (gameState == 2 && !moving) {
        if (isSingleplayer()) {
            if (pocketedEight) {
                int remaining = 0;
                for (int i = 1; i < 9; i++) {
                    if (balls[i][17] == 0 && balls[i][6] != 8) remaining++;
                }
                if (remaining == 0 && !pocketedCue) {
                    winMessage = "victory";
                } else {
                    winMessage = "you are loser";
                }
                winMessageUntil = client.time() + 5000;
                isSpawned = false;
                gameState = 0;
            } else {
                if (pocketedCue) gameState = 3;
                else gameState = 0;
                myTurn = true;
            }
        } else {
            boolean shooterWasHost = turnIsHost;
            boolean isWin = false;
            boolean isLoss = false;

            if (pocketedEight) {
                int remaining = 0;
                for (int i = 1; i < 9; i++) {
                    if (balls[i][17] == 0 && balls[i][6] != 8) remaining++;
                }
                if (remaining == 0 && !pocketedCue) isWin = true;
                else isLoss = true;

                if (isWin) {
                    if ((isHost && shooterWasHost) || (!isHost && !shooterWasHost)) {
                        winMessage = "victory";
                        if (isMultiplayer()) client.chat("/pc !BLD_WN " + myID + " " + myName);
                    } else {
                        winMessage = "you are loser";
                    }
                } else if (isLoss) {
                    if ((isHost && shooterWasHost) || (!isHost && !shooterWasHost)) {
                        winMessage = "you are loser";
                    } else {
                        winMessage = "victory";
                        if (isMultiplayer()) client.chat("/pc !BLD_WN " + myID + " " + myName);
                    }
                }
                if (winMessage.startsWith(" has")) winMessage = "Someone" + winMessage;
                winMessageUntil = client.time() + 5000;
                isSpawned = false;
                gameState = 0;
            } else {
                if (pocketedCue) {
                    turnIsHost = !turnIsHost;
                    gameState = 3; 
                } else if (pocketedRegular) {
                    gameState = 0;
                } else {
                    turnIsHost = !turnIsHost;
                    gameState = 0;
                }
                
                if (isBotMode()) {
                    myTurn = turnIsHost; 
                } else {
                    myTurn = (isHost == turnIsHost);
                }
            }
        }
    } else if (gameState == 0 || gameState == 1) {
        if (moving) {
            gameState = 2;
        }
    }

    if (!guiOpen) {
        if (gameState == 0 && myTurn) {
            if (isMiddleDown && !wasMiddleDown && balls[0][9] == 1 && balls[0][17] == 0) {
                if (Math.abs(balls[0][7]) < 0.005 && Math.abs(balls[0][8]) < 0.005) {
                    gameState = 1; chargePower = 1; smoothCharge = 1; lockedSlot = inventory.getSlot(); 
                }
            }
        } else if (gameState == 1 && myTurn) {
            if (lockedSlot != -1 && inventory.getSlot() != lockedSlot) inventory.setSlot(lockedSlot);

            if (isMiddleDown && !wasMiddleDown) { 
                pocketedRegular = false;
                pocketedCue = false; pocketedEight = false;

                double playerYaw = render.getRotations()[0];
                double dx = -Math.sin(Math.toRadians(playerYaw)), dz = Math.cos(Math.toRadians(playerYaw));
                double force = (chargePower / 100.0) * 1.5; 
                
                balls[0][7] = dx * force; 
                balls[0][8] = dz * force;
                
                if (isMultiplayer()) client.chat("/pc !BLD_SH " + myID + " " + (dx * force) + " " + (dz * force));
                
                gameState = 2; 
                myTurn = false; 
                if (isSingleplayer()) myTurn = true; 
                
                chargePower = 0; smoothCharge = 0; lockedSlot = -1;
                client.playSound("random.bow", 1.0f, 1.0f); 
            } else if (isJumpDown && !wasJumpDown) { 
                gameState = 0; chargePower = 0; smoothCharge = 0; lockedSlot = -1;
            }
        } else if (gameState == 3 && myTurn) {
            if ((isMiddleDown && !wasMiddleDown || isSneakDown && !wasSneakDown) && placementValid) {
                balls[0][0] = hitX;
                balls[0][1] = startY + tH + 0.05 + bRadius;
                balls[0][2] = hitZ;
                balls[0][7] = 0; balls[0][8] = 0; 
                balls[0][9] = 1; balls[0][17] = 0;
                balls[0][10] = hitX; balls[0][11] = hitZ;
                balls[0][12] = 0; balls[0][13] = 0; balls[0][16] = 0;
                
                if (isMultiplayer()) client.chat("/pc !BLD_PL " + myID + " " + hitX + " " + hitZ);
                gameState = 0; 
            }
        }
    }

    if (gameState != 1) lockedSlot = -1;

    wasMiddleDown = isMiddleDown; 
    wasJumpDown = isJumpDown;
    wasSneakDown = isSneakDown;

    if (balls != null) {
        for (int i = 0; i < balls.length; i++) {
            balls[i][10] = balls[i][0]; balls[i][11] = balls[i][2];  
            balls[i][14] = balls[i][12]; balls[i][15] = balls[i][13]; 
        }

        for (int i = 0; i < balls.length; i++) {
            if (balls[i][9] == 0) continue;
            if (balls[i][17] == 1) {
                balls[i][16] -= 0.035; balls[i][1] += balls[i][16]; 
                balls[i][7] *= 0.85; balls[i][8] *= 0.85;
                balls[i][0] += balls[i][7]; balls[i][2] += balls[i][8];

                if (balls[i][1] < startY + tH - 0.5) {
                    if (i == 0) {
                        balls[0][7] = 0; balls[0][8] = 0; balls[0][16] = 0;
                        balls[0][12] = 0; balls[0][13] = 0; balls[0][17] = 0; 
                        balls[0][9] = 0; 
                        client.playSound("random.fizz", 1.0f, 1.0f); 
                    } else {
                        balls[i][9] = 0; client.playSound("random.orb", 1.0f, 1.0f); 
                    }
                }
            }
        }

        int steps = 8;
        for (int s = 0; s < steps; s++) {
            for (int i = 0; i < balls.length; i++) {
                if (balls[i][9] == 0 || balls[i][17] == 1) continue; 
                balls[i][0] += balls[i][7] / steps; balls[i][2] += balls[i][8] / steps;
                balls[i][7] *= 0.995; balls[i][8] *= 0.995;
                if (Math.abs(balls[i][7]) < 0.0001) balls[i][7] = 0;
                if (Math.abs(balls[i][8]) < 0.0001) balls[i][8] = 0;
                
                double minX = startX + outW + inW + bRadius, maxX = startX + outW + inW + tW - bRadius;
                double minZ = startZ + outW + inW + bRadius, maxZ = startZ + outW + inW + tL - bRadius;
                if (balls[i][0] < minX) { balls[i][0] = minX; balls[i][7] *= -0.8; }
                if (balls[i][0] > maxX) { balls[i][0] = maxX; balls[i][7] *= -0.8; }
                if (balls[i][2] < minZ) { balls[i][2] = minZ; balls[i][8] *= -0.8; }
                if (balls[i][2] > maxZ) { balls[i][2] = maxZ; balls[i][8] *= -0.8; }
            }
            
            for (int i = 0; i < balls.length; i++) {
                if (balls[i][9] == 0 || balls[i][17] == 1) continue;
                for (int j = i + 1; j < balls.length; j++) {
                    if (balls[j][9] == 0 || balls[j][17] == 1) continue;
                    double dx = balls[j][0] - balls[i][0], dz = balls[j][2] - balls[i][2];
                    double distSq = dx*dx + dz*dz, minDist = bRadius * 2;
                    if (distSq < minDist*minDist && distSq > 0.0001) {
                        double dist = Math.sqrt(distSq), overlap = minDist - dist;
                        double nx = dx / dist, nz = dz / dist;
                        balls[i][0] -= nx * overlap / 2.0; balls[i][2] -= nz * overlap / 2.0;
                        balls[j][0] += nx * overlap / 2.0; balls[j][2] += nz * overlap / 2.0;
                        double v1n = balls[i][7]*nx + balls[i][8]*nz, v2n = balls[j][7]*nx + balls[j][8]*nz;
                        balls[i][7] += (v2n - v1n) * nx; balls[i][8] += (v2n - v1n) * nz;
                        balls[j][7] += (v1n - v2n) * nx; balls[j][8] += (v1n - v2n) * nz;
                    }
                }
            }
            
            double tableX = startX + outW + inW, tableZ = startZ + outW + inW;
            double[][] pockets = {
                {tableX, tableZ}, {tableX + tW, tableZ}, {tableX, tableZ + tL/2}, 
                {tableX + tW, tableZ + tL/2}, {tableX, tableZ + tL}, {tableX + tW, tableZ + tL}
            };
            
            for (int i = 0; i < balls.length; i++) {
                if (balls[i][9] == 0 || balls[i][17] == 1) continue;
                for (int p = 0; p < 6; p++) {
                    double dx = balls[i][0] - pockets[p][0], dz = balls[i][2] - pockets[p][1];
                    if (dx*dx + dz*dz < (r * 0.85)*(r * 0.85)) { 
                        if (balls[i][17] == 0) { 
                            balls[i][17] = 1; balls[i][16] = -0.02; 
                            client.playSound("random.pop", 1.0f, 0.7f); 
                            
                            if (i == 0) pocketedCue = true;
                            else if (balls[i][6] == 8) pocketedEight = true;
                            else pocketedRegular = true;

                            if (i != 0 && confetti != null) {
                                int toSpawn = 60 + (int)(Math.random() * 30); 
                                for (int c = 0; c < confetti.length && toSpawn > 0; c++) {
                                    if (confetti[c][0] == 0) { 
                                        confetti[c][0] = 1; 
                                        confetti[c][1] = pockets[p][0]; 
                                        confetti[c][2] = startY + tH + 0.05; 
                                        confetti[c][3] = pockets[p][1]; 
                                        
                                        double vx = (Math.random() - 0.5) * 2.0;
                                        double vy = Math.random() + 0.1;
                                        double vz = (Math.random() - 0.5) * 2.0;
                                        
                                        double len = Math.sqrt(vx*vx + vy*vy + vz*vz);
                                        if (len == 0) len = 1.0;
                                        vx /= len; vy /= len; vz /= len;
                                        
                                        double speed = 0.30 + Math.random() * 0.15; 
                                        
                                        confetti[c][4] = vx * speed; 
                                        confetti[c][5] = vy * speed; 
                                        confetti[c][6] = vz * speed; 
                                        
                                        confetti[c][7] = balls[i][3]; confetti[c][8] = balls[i][4]; confetti[c][9] = balls[i][5]; 
                                        confetti[c][10] = 0; 
                                        confetti[c][11] = 17 + Math.random() * 13; 
                                        confetti[c][12] = confetti[c][1]; confetti[c][13] = confetti[c][2]; confetti[c][14] = confetti[c][3]; 
                                        confetti[c][15] = Math.random() * 360; 
                                        
                                        toSpawn--;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        for (int i = 0; i < balls.length; i++) {
            if (balls[i][9] == 0 || balls[i][17] == 1) continue;
            double netDx = balls[i][0] - balls[i][10], netDz = balls[i][2] - balls[i][11];
            if (Math.abs(netDx) > 0.0001 || Math.abs(netDz) > 0.0001) {
                balls[i][12] += (netDz / bRadius) * (180.0 / Math.PI); balls[i][13] -= (netDx / bRadius) * (180.0 / Math.PI); 
            }
        }
    }
    
    if (confetti != null) {
        for (int i = 0; i < confetti.length; i++) {
            if (confetti[i][0] == 1) {
                confetti[i][12] = confetti[i][1]; confetti[i][13] = confetti[i][2]; confetti[i][14] = confetti[i][3]; 
                confetti[i][1] += confetti[i][4]; confetti[i][2] += confetti[i][5]; confetti[i][3] += confetti[i][6]; 
                
                double lifeRatio = confetti[i][10] / confetti[i][11];
                if (lifeRatio > 0.75) {
                    confetti[i][4] *= 0.4; confetti[i][6] *= 0.4; confetti[i][5] -= 0.025; 
                } else {
                    confetti[i][4] *= 0.82; confetti[i][5] *= 0.82; confetti[i][6] *= 0.82; 
                }
                
                if (confetti[i][2] < startY) confetti[i][2] = startY;
                confetti[i][10]++; 
                if (confetti[i][10] >= confetti[i][11]) confetti[i][0] = 0; 
            }
        }
    }
}

void onRenderWorld(float partialTicks) {
    if (!isSpawned || balls == null) return;

    gl.push(); gl.enable(3042); gl.blend(true); gl.enable(2929); 
    gl.disable(2884); gl.texture2d(false); gl.disableItemLighting();

    Vec3 cam = render.getPosition();
    gl.translate(-cam.x, -cam.y, -cam.z);

    double bX = startX, bZ = startZ;
    double bW = tW + (inW*2) + (outW*2), bL = tL + (inW*2) + (outW*2); 
    double py = startY + tH; 
    double tableX = bX + outW + inW, tableZ = bZ + outW + inW;

    drawBox3D(bX, startY, bZ, bW, 0.15, bL, 120, 70, 40, 255);
    drawBox3D(bX + 0.1, startY + 0.15, bZ + 0.1, bW - 0.2, tH - 0.3, bL - 0.2, 95, 55, 30, 255);
    drawBox3D(bX, startY + tH - 0.15, bZ, bW, 0.15, bL, 120, 70, 40, 255);
    
    drawBox3D(bX, py, bZ, bW, cH, outW, 120, 70, 40, 255); 
    drawBox3D(bX, py, bZ + bL - outW, bW, cH, outW, 120, 70, 40, 255); 
    drawBox3D(bX, py, bZ + outW, outW, cH, bL - (outW*2), 120, 70, 40, 255); 
    drawBox3D(bX + bW - outW, py, bZ + outW, outW, cH, bL - (outW*2), 120, 70, 40, 255); 

    double topBotLen = tW - (gap*2), sideLen = (tL/2) - (gap*2); 
    drawBox3D(tableX + gap, py, tableZ - inW, topBotLen, cH, inW, 25, 115, 60, 255); 
    drawBox3D(tableX + gap, py, tableZ + tL, topBotLen, cH, inW, 25, 115, 60, 255); 
    drawBox3D(tableX - inW, py, tableZ + gap, inW, cH, sideLen, 25, 115, 60, 255); 
    drawBox3D(tableX - inW, py, tableZ + (tL/2) + gap, inW, cH, sideLen, 25, 115, 60, 255); 
    drawBox3D(tableX + tW, py, tableZ + gap, inW, cH, sideLen, 25, 115, 60, 255); 
    drawBox3D(tableX + tW, py, tableZ + (tL/2) + gap, inW, cH, sideLen, 25, 115, 60, 255); 

    double capSize = 0.24, capThick = 0.015, capY = py + cH + 0.002, offset = (outW - capSize) / 2.0; 
    drawBox3D(bX + offset, capY, bZ + offset, capSize, capThick, capSize, 215, 165, 95, 255); 
    drawBox3D(bX + bW - outW + offset, capY, bZ + offset, capSize, capThick, capSize, 215, 165, 95, 255); 
    drawBox3D(bX + offset, capY, bZ + bL - outW + offset, capSize, capThick, capSize, 215, 165, 95, 255); 
    drawBox3D(bX + bW - outW + offset, capY, bZ + bL - outW + offset, capSize, capThick, capSize, 215, 165, 95, 255); 
    double midZ = bZ + (bL / 2.0) - (capSize / 2.0);
    drawBox3D(bX + offset, capY, midZ, capSize, capThick, capSize, 215, 165, 95, 255); 
    drawBox3D(bX + bW - outW + offset, capY, midZ, capSize, capThick, capSize, 215, 165, 95, 255); 

    double dS = 0.085, sW = dS * 2; double[] spread = {0.2, 0.5, 0.8}; 
    for (int i = 0; i < 3; i++) { 
        double dx = tableX + (tW * spread[i]);
        drawBox3D(dx - dS, capY, bZ + outW/2.0 - dS, sW, capThick, sW, 245, 235, 180, 255);
        drawBox3D(dx - dS, capY, bZ + bL - outW/2.0 - dS, sW, capThick, sW, 245, 235, 180, 255);
    }
    for (int i = 0; i < 3; i++) { 
        double dz1 = tableZ + ((tL/2.0) * spread[i]), dz2 = tableZ + (tL/2.0) + ((tL/2.0) * spread[i]);
        drawBox3D(bX + outW/2.0 - dS, capY, dz1 - dS, sW, capThick, sW, 245, 235, 180, 255);
        drawBox3D(bX + bW - outW/2.0 - dS, capY, dz1 - dS, sW, capThick, sW, 245, 235, 180, 255);
        drawBox3D(bX + outW/2.0 - dS, capY, dz2 - dS, sW, capThick, sW, 245, 235, 180, 255);
        drawBox3D(bX + bW - outW/2.0 - dS, capY, dz2 - dS, sW, capThick, sW, 245, 235, 180, 255);
    }

    drawBox3D(tableX, py, tableZ, tW, 0.05, tL, 20, 100, 50, 255);
    double trimThick = 0.01, trimH = 0.008, trimY = py + cH - trimH; 
    drawBox3D(tableX + gap, trimY, tableZ, topBotLen, trimH, trimThick, 170, 170, 170, 255);
    drawBox3D(tableX + gap, trimY, tableZ + tL - trimThick, topBotLen, trimH, trimThick, 170, 170, 170, 255);
    drawBox3D(tableX, trimY, tableZ + gap, trimThick, trimH, sideLen, 170, 170, 170, 255);
    drawBox3D(tableX, trimY, tableZ + (tL/2) + gap, trimThick, trimH, sideLen, 170, 170, 170, 255);
    drawBox3D(tableX + tW - trimThick, trimY, tableZ + gap, trimThick, trimH, sideLen, 170, 170, 170, 255);
    drawBox3D(tableX + tW - trimThick, trimY, tableZ + (tL/2) + gap, trimThick, trimH, sideLen, 170, 170, 170, 255);

    double holeY = py + 0.06; 
    drawPocket(tableX, holeY, tableZ, r); drawPocket(tableX + tW, holeY, tableZ, r); 
    drawPocket(tableX, holeY, tableZ + (tL/2), r); drawPocket(tableX + tW, holeY, tableZ + (tL/2), r); 
    drawPocket(tableX, holeY, tableZ + tL, r); drawPocket(tableX + tW, holeY, tableZ + tL, r); 

    if (confetti != null) {
        float viewerYaw = client.getPlayer().getYaw();
        float viewerPitch = client.getPlayer().getPitch();
        for (int i = 0; i < confetti.length; i++) {
            if (confetti[i][0] == 1) { 
                double rX = confetti[i][12] + (confetti[i][1] - confetti[i][12]) * partialTicks;
                double rY = confetti[i][13] + (confetti[i][2] - confetti[i][13]) * partialTicks;
                double rZ = confetti[i][14] + (confetti[i][3] - confetti[i][14]) * partialTicks;
                double lifeRatio = confetti[i][10] / confetti[i][11]; 
                double size = 0.132; 
                int alpha = 255;
                if (lifeRatio > 0.5) {
                    alpha = (int)(255 * (1.0 - ((lifeRatio - 0.5) / 0.5)));
                    size = 0.132 * (1.0 - ((lifeRatio - 0.5) * 0.4)); 
                }
                if (alpha < 0) alpha = 0;
                if (alpha > 5) { 
                    gl.push(); gl.translate(rX, rY, rZ);
                    gl.rotate(180.0f - viewerYaw, 0, 1, 0); gl.rotate(-viewerPitch, 1, 0, 0); gl.rotate((float)confetti[i][15], 0, 0, 1);
                    gl.color((int)confetti[i][7], (int)confetti[i][8], (int)confetti[i][9], alpha);
                    gl.begin(7); gl.vertex3(-size/2, -size/2, 0); gl.vertex3(-size/2, size/2, 0); gl.vertex3(size/2, size/2, 0); gl.vertex3(size/2, -size/2, 0); gl.end();
                    gl.pop();
                }
            }
        }
    }

    if (gameState == 3 && myTurn) {
        Entity player = client.getPlayer();
        Vec3 pos = player.getPosition();
        Vec3 lastPos = player.getLastPosition();

        double px = lastPos.x + (pos.x - lastPos.x) * partialTicks;
        double pyInterp = lastPos.y + (pos.y - lastPos.y) * partialTicks + player.getEyeHeight();
        double pz = lastPos.z + (pos.z - lastPos.z) * partialTicks;

        float yaw = player.getPrevYaw() + (player.getYaw() - player.getPrevYaw()) * partialTicks;
        float pitch = player.getPrevPitch() + (player.getPitch() - player.getPrevPitch()) * partialTicks;

        double rY = Math.toRadians(yaw);
        double rP = Math.toRadians(pitch);

        double dirX = -Math.sin(rY) * Math.cos(rP);
        double dirY = -Math.sin(rP);
        double dirZ = Math.cos(rY) * Math.cos(rP);

        double planeY = startY + tH + 0.05 + bRadius;
        
        if (dirY < -0.01) {
            double tDist = (planeY - pyInterp) / dirY;
            double vHitX = px + dirX * tDist;
            double vHitZ = pz + dirZ * tDist;

            boolean vValid = true;
            double minX = tableX + bRadius, maxX = tableX + tW - bRadius;
            double minZ = tableZ + bRadius, maxZ = tableZ + tL - bRadius;

            if (vHitX < minX || vHitX > maxX || vHitZ < minZ || vHitZ > maxZ) vValid = false;

            if (vValid) {
                for (int i = 1; i < balls.length; i++) {
                    if (balls[i][9] == 1 && balls[i][17] == 0) {
                        double bRX = balls[i][10] + (balls[i][0] - balls[i][10]) * partialTicks;
                        double bRZ = balls[i][11] + (balls[i][2] - balls[i][11]) * partialTicks;
                        double distSq = (vHitX - bRX) * (vHitX - bRX) + (vHitZ - bRZ) * (vHitZ - bRZ);
                        if (distSq <= (bRadius * 2.0) * (bRadius * 2.0)) {
                            vValid = false; break;
                        }
                    }
                }
            }

            if (vValid) {
                double[][] pockets = {
                    {tableX, tableZ}, {tableX + tW, tableZ}, {tableX, tableZ + tL/2}, 
                    {tableX + tW, tableZ + tL/2}, {tableX, tableZ + tL}, {tableX + tW, tableZ + tL}
                };
                for (int p = 0; p < 6; p++) {
                    double pdx = vHitX - pockets[p][0], pdz = vHitZ - pockets[p][1];
                    if (pdx*pdx + pdz*pdz < (r * 1.0)*(r * 1.0)) { 
                        vValid = false; break;
                    }
                }
            }

            gl.depthMask(false); gl.push(); gl.translate(vHitX, planeY, vHitZ);
            if (vValid) drawSphereAtOrigin(bRadius, 50, 255, 50, 150, false, 0, 0);
            else drawSphereAtOrigin(bRadius, 255, 50, 50, 150, false, 0, 0);
            gl.pop(); gl.depthMask(true);
        }
    }

    for (int i = 0; i < balls.length; i++) {
        if (balls[i][9] == 0) continue; 
        double renderX = balls[i][10] + (balls[i][0] - balls[i][10]) * partialTicks;
        double renderZ = balls[i][11] + (balls[i][2] - balls[i][11]) * partialTicks;
        double renderY = balls[i][1] + (balls[i][17] == 1 ? (balls[i][16] * partialTicks) : 0); 
        double rX = balls[i][14] + (balls[i][12] - balls[i][14]) * partialTicks;
        double rZ = balls[i][15] + (balls[i][13] - balls[i][15]) * partialTicks;
        int num = (int)balls[i][6]; boolean hasWhiteCircle = (num > 0); 

        if (balls[i][17] == 0) drawShadow(renderX, py + 0.052, renderZ, bRadius * 1.15); 
        gl.push(); gl.translate(renderX, renderY, renderZ); 
        gl.rotate((float)rX, 1.0f, 0.0f, 0.0f); gl.rotate((float)rZ, 0.0f, 0.0f, 1.0f); 
        drawSphereAtOrigin(bRadius, (int)balls[i][3], (int)balls[i][4], (int)balls[i][5], 255, hasWhiteCircle, rX, rZ);
        if (num > 0) {
            draw3DNumberAtOrigin(num, 0.1, bRadius + 0.002); 
            gl.push(); gl.rotate(180.0f, 1.0f, 0.0f, 0.0f); draw3DNumberAtOrigin(num, 0.1, bRadius + 0.002); gl.pop();
        }
        gl.pop();
    }

    if (gameState == 1 && balls[0][9] == 1 && balls[0][17] == 0 && myTurn) {
        Entity player = client.getPlayer();
        float playerYaw = player.getPrevYaw() + (player.getYaw() - player.getPrevYaw()) * partialTicks;
        double dx = -Math.sin(Math.toRadians(playerYaw)), dz = Math.cos(Math.toRadians(playerYaw));
        double cx = balls[0][10] + (balls[0][0] - balls[0][10]) * partialTicks, cy = balls[0][1], cz = balls[0][11] + (balls[0][2] - balls[0][11]) * partialTicks;
        
        double rayX = cx, rayZ = cz, step = 0.05, maxDist = 25.0; 
        double minX = startX + outW + inW + bRadius, maxX = startX + outW + inW + tW - bRadius;
        double minZ = startZ + outW + inW + bRadius, maxZ = startZ + outW + inW + tL - bRadius;

        boolean hit = false;
        for (double d = 0; d < maxDist; d += step) {
            rayX += dx * step; rayZ += dz * step;
            if (rayX <= minX || rayX >= maxX || rayZ <= minZ || rayZ >= maxZ) {
                if (rayX <= minX) rayX = minX; if (rayX >= maxX) rayX = maxX;
                if (rayZ <= minZ) rayZ = minZ; if (rayZ >= maxZ) rayZ = maxZ;
                hit = true; break;
            }
            for (int i = 1; i < balls.length; i++) {
                if (balls[i][9] == 0 || balls[i][17] == 1) continue;
                double bx = balls[i][10] + (balls[i][0] - balls[i][10]) * partialTicks, bz = balls[i][11] + (balls[i][2] - balls[i][11]) * partialTicks;
                if ((rayX - bx) * (rayX - bx) + (rayZ - bz) * (rayZ - bz) <= (bRadius * 2.0) * (bRadius * 2.0)) { hit = true; break; }
            }
            if (hit) break;
        }
        gl.disable(2929); gl.lineWidth(3.0f); gl.color(255, 255, 255, 120); gl.begin(3); 
        gl.vertex3(cx + dx * bRadius, cy, cz + dz * bRadius); gl.vertex3(rayX, cy, rayZ); gl.end(); gl.enable(2929); 
        gl.depthMask(false); gl.push(); gl.translate(rayX, cy, rayZ); drawSphereAtOrigin(bRadius, 255, 255, 255, 60, false, 0, 0); gl.pop(); gl.depthMask(true); 
    }

    gl.enable(2884); gl.texture2d(true); gl.enableItemLighting(false); gl.pop();
}

void onRenderTick(float partialTicks) {
    if (isSpawned || client.time() < winMessageUntil) drawStatsPanel();
    if (!client.getScreen().equals("")) return;

    int[] display = client.getDisplaySize(); 
    float sx = display[0] / 2.0f;
    float sy = display[1] / 2.0f; 

    if (client.time() < winMessageUntil && !winMessage.equals("")) {
        gl.push();
        gl.translate(sx, sy - 40.0f, 0);
        gl.scale(3.0f, 3.0f, 1.0f);
        int winColor = winMessage.equals("you are loser") ? 0xFF5555
            : (winMessage.equals("victory") ? 0x55FF55 : 0xFFFF55);
        render.text(winMessage, -(render.getFontWidth(winMessage) / 2.0f), 0, 1.0f, winColor, true);
        gl.pop();
    }

    if (isGuestMode() && !isSpawned) {
        drawCenteredText("Waiting for host to spawn the table...", sx, sy + 15.0f, 0xFFFF55);
        drawCenteredText("Make sure you're in a party with the host and using party chat!", sx, sy + 27.0f, 0xAAAAAA);
        return;
    }

    if (isHostMode() && !isSpawned) {
        drawCenteredText("Press [" + spawnKey + "] to spawn the table.", sx, sy + 15.0f, 0xFFFF55);
        drawCenteredText("Make sure you're in a party with the guest and using party chat!", sx, sy + 27.0f, 0xAAAAAA);
        return;
    }

    if (!isSpawned || balls == null) return;

    if (gameState == 0 || gameState == 3) {
        float textY = sy + 25.0f;
        
        if (isSingleplayer()) {
            if (gameState == 0) drawCenteredText("Press middle click to start aiming", sx, textY + 12.0f, 0xFFFFFF);
            if (gameState == 3) drawCenteredText("Press middle click or sneak to place the ball", sx, textY + 12.0f, 0xFFFFFF);
        } else {
            String currentShooter = turnIsHost ? hostName : guestName;
            if (currentShooter == null || currentShooter.equals("")) currentShooter = turnIsHost ? "Player 1" : "Player 2";

            if (!myTurn) {
                drawCenteredText("Wait for " + currentShooter + "'s turn", sx, textY, 0xFF5555);
            } else {
                drawCenteredText("It's your turn!", sx, textY, 0x55FF55);
                if (gameState == 0) drawCenteredText("Press middle click to start aiming", sx, textY + 12.0f, 0xFFFFFF);
                if (gameState == 3) drawCenteredText("Press middle click or sneak to place the ball", sx, textY + 12.0f, 0xFFFFFF);
            }
        }
    }
    
    if (gameState == 1 && balls[0][9] == 1 && balls[0][17] == 0 && myTurn) {
        smoothCharge += (chargePower - smoothCharge) * 0.25;
        float w = 80, h = 5, bx = sx - w/2, by = sy + 20.0f; 

        render.roundedRect(bx - 4, by - 4, bx + w + 4, by + h + 4, (h/2) + 2.0f, 0x0C000000); 
        render.roundedRect(bx - 3, by - 3, bx + w + 3, by + h + 3, (h/2) + 1.5f, 0x15000000);
        render.roundedRect(bx - 2, by - 2, bx + w + 2, by + h + 2, (h/2) + 1.0f, 0x25000000);
        render.roundedRect(bx - 1, by - 1, bx + w + 1, by + h + 1, (h/2) + 1.0f, 0xFF000000); 
        render.roundedRect(bx, by, bx + w, by + h, h/2, 0xFF666666); 
        
        float fill = (float)(smoothCharge / 100.0) * w;
        if (fill > 1) render.roundedRect(bx, by, bx + fill, by + h, Math.min(h/2, fill / 2.0f), 0xFFECA124); 
        
        for (int i = 1; i <= 4; i++) { 
            float tickX = bx + (w * (i * 0.2f)); 
            render.rect(tickX, by + 1.0f, tickX + 1.0f, by + h - 1.0f, 0x77FFFFFF); 
        }
        
        String pText = (int)chargePower + "%";
        render.text(pText, sx - (render.getFontWidth(pText) / 2.0f), by + h + 6.0f, 1.0f, 0xFFFFFF, true); 

        float instY = by + h + 20.0f;
        drawCenteredText("Press middle click again to shoot", sx, instY, 0xFFFF55);
        drawCenteredText("Use the scroll wheel to adjust the hit strength!", sx, instY + 12.0f, 0xAAAAAA);
        drawCenteredText("Jump to cancel your hit!", sx, instY + 24.0f, 0xFF5555);
    }
}

void drawCenteredText(String text, float x, float y, int color) {
    render.text(text, x - (render.getFontWidth(text) / 2.0f), y, 1.0f, color, true);
}

void drawBox3D(double x, double y, double z, double w, double h, double d, int r, int g, int b, int a) {
    gl.color((int)(r*0.4), (int)(g*0.4), (int)(b*0.4), a); gl.begin(7); gl.vertex3(x, y, z); gl.vertex3(x+w, y, z); gl.vertex3(x+w, y, z+d); gl.vertex3(x, y, z+d); gl.end();
    gl.color(r, g, b, a); gl.begin(7); gl.vertex3(x, y+h, z); gl.vertex3(x, y+h, z+d); gl.vertex3(x+w, y+h, z+d); gl.vertex3(x+w, y+h, z); gl.end();
    gl.color((int)(r*0.75), (int)(g*0.75), (int)(b*0.75), a); gl.begin(7); gl.vertex3(x, y, z); gl.vertex3(x, y+h, z); gl.vertex3(x+w, y+h, z); gl.vertex3(x+w, y, z); gl.end();
    gl.begin(7); gl.vertex3(x, y, z+d); gl.vertex3(x+w, y, z+d); gl.vertex3(x+w, y+h, z+d); gl.vertex3(x, y+h, z+d); gl.end();
    gl.color((int)(r*0.6), (int)(g*0.6), (int)(b*0.6), a); gl.begin(7); gl.vertex3(x, y, z); gl.vertex3(x, y, z+d); gl.vertex3(x, y+h, z+d); gl.vertex3(x, y+h, z); gl.end();
    gl.begin(7); gl.vertex3(x+w, y, z); gl.vertex3(x+w, y+h, z); gl.vertex3(x+w, y+h, z+d); gl.vertex3(x+w, y, z+d); gl.end();
}

void drawPocket(double cx, double cy, double cz, double radius) {
    gl.color(60, 30, 10, 255); gl.begin(6); gl.vertex3(cx, cy, cz); for (int i = 0; i <= 360; i += 5) gl.vertex3(cx + Math.cos(Math.toRadians(i)) * (radius+0.10), cy, cz + Math.sin(Math.toRadians(i)) * (radius+0.10)); gl.end();
    gl.color(190, 130, 70, 255); gl.begin(6); gl.vertex3(cx, cy+0.005, cz); for (int i = 0; i <= 360; i += 5) gl.vertex3(cx + Math.cos(Math.toRadians(i)) * (radius+0.05), cy+0.005, cz + Math.sin(Math.toRadians(i)) * (radius+0.05)); gl.end();
    gl.color(5, 5, 5, 255); gl.begin(6); gl.vertex3(cx, cy+0.010, cz); for (int i = 0; i <= 360; i += 5) gl.vertex3(cx + Math.cos(Math.toRadians(i)) * radius, cy+0.010, cz + Math.sin(Math.toRadians(i)) * radius); gl.end();
}

void drawShadow(double cx, double cy, double cz, double radius) { gl.color(10, 30, 10, 150); gl.begin(6); gl.vertex3(cx, cy, cz); for (int i = 0; i <= 360; i += 15) gl.vertex3(cx + Math.cos(Math.toRadians(i)) * radius, cy, cz + Math.sin(Math.toRadians(i)) * radius); gl.end(); }

void drawSphereAtOrigin(double radius, int r, int g, int b, int a, boolean hasCircle, double rX, double rZ) {
    double radX = Math.toRadians(rX), radZ = Math.toRadians(rZ), sX = Math.sin(radX), cX = Math.cos(radX), sZ = Math.sin(radZ), cZ = Math.cos(radZ);
    int stacks = 16, slices = 16; gl.begin(7); 
    for (int i = 0; i < stacks; i++) {
        double l0 = Math.PI*(-0.5+(double)i/stacks), l1 = Math.PI*(-0.5+(double)(i+1)/stacks);
        double y0 = radius*Math.sin(l0), r0 = radius*Math.cos(l0), y1 = radius*Math.sin(l1), r1 = radius*Math.cos(l1);
        boolean w0 = hasCircle && (l0 > 1.0 || l0 < -1.0), w1 = hasCircle && (l1 > 1.0 || l1 < -1.0);
        for (int j = 0; j < slices; j++) {
            double ln0 = 2*Math.PI*(double)j/slices, ln1 = 2*Math.PI*(double)(j+1)/slices;
            double x1 = r0*Math.cos(ln0), z1 = r0*Math.sin(ln0), x2 = r1*Math.cos(ln0), z2 = r1*Math.sin(ln0);
            double x3 = r1*Math.cos(ln1), z3 = r1*Math.sin(ln1), x4 = r0*Math.cos(ln1), z4 = r0*Math.sin(ln1);
            int r0c = w0?255:r, g0c = w0?255:g, b0c = w0?255:b, r1c = w1?255:r, g1c = w1?255:g, b1c = w1?255:b;
            double wy1 = (x1*sZ + y0*cZ)*cX - z1*sX; double shade1 = 0.85 + 0.15*(wy1/radius); gl.color((int)Math.max(0, Math.min(255, r0c*shade1)), (int)Math.max(0, Math.min(255, g0c*shade1)), (int)Math.max(0, Math.min(255, b0c*shade1)), a); gl.vertex3(x1, y0, z1); 
            double wy4 = (x4*sZ + y0*cZ)*cX - z4*sX; double shade4 = 0.85 + 0.15*(wy4/radius); gl.color((int)Math.max(0, Math.min(255, r0c*shade4)), (int)Math.max(0, Math.min(255, g0c*shade4)), (int)Math.max(0, Math.min(255, b0c*shade4)), a); gl.vertex3(x4, y0, z4);
            double wy3 = (x3*sZ + y1*cZ)*cX - z3*sX; double shade3 = 0.85 + 0.15*(wy3/radius); gl.color((int)Math.max(0, Math.min(255, r1c*shade3)), (int)Math.max(0, Math.min(255, g1c*shade3)), (int)Math.max(0, Math.min(255, b1c*shade3)), a); gl.vertex3(x3, y1, z3); 
            double wy2 = (x2*sZ + y1*cZ)*cX - z2*sX; double shade2 = 0.85 + 0.15*(wy2/radius); gl.color((int)Math.max(0, Math.min(255, r1c*shade2)), (int)Math.max(0, Math.min(255, g1c*shade2)), (int)Math.max(0, Math.min(255, b1c*shade2)), a); gl.vertex3(x2, y1, z2);
        }
    } gl.end();
}

void draw3DNumberAtOrigin(int num, double size, double cyOffset) {
    String map = getDigitMap(num); double p = size / 5.0; gl.color(10, 10, 10, 255); gl.begin(7); 
    for (int i = 0; i < 15; i++) if (map.charAt(i) == 'X') {
        double px = ((i%3)-1)*p, pz = ((i/3)-2)*p; gl.vertex3(px-p/2, cyOffset, pz-p/2); gl.vertex3(px-p/2, cyOffset, pz+p/2); gl.vertex3(px+p/2, cyOffset, pz+p/2); gl.vertex3(px+p/2, cyOffset, pz-p/2);
    } gl.end();
}

String getDigitMap(int num) {
    if (num==1) return ".X.XX..X..X.XXX"; if (num==2) return "XXX..XXXXX..XXX"; if (num==3) return "XXX..XXXX..XXXX";
    if (num==4) return "X.XX.XXXX..X..X"; if (num==5) return "XXXX..XXX..XXXX"; if (num==6) return "XXXX..XXXX.XXXX";
    if (num==7) return "XXX..X..X..X..X"; if (num==8) return "XXXX.XXXXX.XXXX"; if (num==9) return "XXXX.XXXX..XXXX"; return "..............."; 
}

// ---------------------------------------------------------------- stats

int myWins = 0, oppWins = 0;
long countedUntil = 0;

void drawStatsPanel() {
    int[] display = client.getDisplaySize();
    float rowH = render.getFontHeight() + 3;
    float x2 = display[0] - 6, x1 = x2 - 104, y1 = 34;
    String other = isHost ? guestName : hostName;
    if (other.equals("")) other = "Solo";
    if (other.length() > 12) other = other.substring(0, 12);
    render.roundedRect(x1, y1, x2, y1 + rowH * 3 + 6, 4f, 0xB0111111);
    render.text(util.color("&6&lBILLIARDS"), x1 + 6, y1 + 5, 1.0f, 0xFFFFAA00, true);
    render.text(util.color("&e" + myName), x1 + 6, y1 + 5 + rowH, 1.0f, 0xFFFFFFFF, true);
    render.text("" + myWins, x2 - 6 - render.getFontWidth("" + myWins), y1 + 5 + rowH, 1.0f, 0xFFFFFFFF, true);
    render.text(util.color("&7" + other), x1 + 6, y1 + 5 + rowH * 2, 1.0f, 0xFFFFFFFF, true);
    render.text("" + oppWins, x2 - 6 - render.getFontWidth("" + oppWins), y1 + 5 + rowH * 2, 1.0f, 0xFFFFFFFF, true);
}
