package com.erg.ergspringboot.lms.internal.game;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Tunable numbers of the firewall game (type HACK) and of every room. Bound from {@code erg.games.balance.*}.
 * First guesses: to be set again after classes have played.
 */
@Component
@ConfigurationProperties(prefix = "erg.games.balance")
public class GameBalance {

    private int decode = 100;
    private int patch = 150;
    /** Hack into a hole: the owner loses nothing. */
    private int hackHole = 100;
    private int hackLock = 150;
    /** A lock most of the class gets wrong. */
    private int hackStrong = 200;
    /** Most a hack takes from the owner's points not stored yet. */
    private int steal = 100;
    private int hackMiss = 50;
    private int server = 150;
    private int serverAll = 300;
    private int shieldMs = 45_000;
    private int finaleMs = 120_000;
    private int maxHoles = 3;
    private int requeueAfter = 3;
    private int countdownMs = 3000;
    private int maxOpenRooms = 200;

    public int getDecode() { return decode; }
    public void setDecode(int decode) { this.decode = decode; }
    public int getPatch() { return patch; }
    public void setPatch(int patch) { this.patch = patch; }
    public int getHackHole() { return hackHole; }
    public void setHackHole(int hackHole) { this.hackHole = hackHole; }
    public int getHackLock() { return hackLock; }
    public void setHackLock(int hackLock) { this.hackLock = hackLock; }
    public int getHackStrong() { return hackStrong; }
    public void setHackStrong(int hackStrong) { this.hackStrong = hackStrong; }
    public int getSteal() { return steal; }
    public void setSteal(int steal) { this.steal = steal; }
    public int getHackMiss() { return hackMiss; }
    public void setHackMiss(int hackMiss) { this.hackMiss = hackMiss; }
    public int getServer() { return server; }
    public void setServer(int server) { this.server = server; }
    public int getServerAll() { return serverAll; }
    public void setServerAll(int serverAll) { this.serverAll = serverAll; }
    public int getShieldMs() { return shieldMs; }
    public void setShieldMs(int shieldMs) { this.shieldMs = shieldMs; }
    public int getFinaleMs() { return finaleMs; }
    public void setFinaleMs(int finaleMs) { this.finaleMs = finaleMs; }
    public int getMaxHoles() { return maxHoles; }
    public void setMaxHoles(int maxHoles) { this.maxHoles = maxHoles; }
    public int getRequeueAfter() { return requeueAfter; }
    public void setRequeueAfter(int requeueAfter) { this.requeueAfter = requeueAfter; }
    public int getCountdownMs() { return countdownMs; }
    public void setCountdownMs(int countdownMs) { this.countdownMs = countdownMs; }
    public int getMaxOpenRooms() { return maxOpenRooms; }
    public void setMaxOpenRooms(int maxOpenRooms) { this.maxOpenRooms = maxOpenRooms; }
}
