package com.erg.ergspringboot.lms.internal.game;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Tunable numbers of the HACK game: what a broken layer pays and what an attack takes. Bound from
 * {@code erg.games.balance.*}. Weights are relative (they need not sum to 100).
 */
@Component
@ConfigurationProperties(prefix = "erg.games.balance")
public class GameBalance {

    /** Data packs a broken vault can hold, in roll order. */
    public static final String[] VAULT_ORDER = {"SMALL", "MEDIUM", "BIG", "RARE"};

    private Map<String, Integer> vaultWeights = new LinkedHashMap<>(Map.of("SMALL", 40, "MEDIUM", 35, "BIG", 18, "RARE", 7));
    private Map<String, Integer> vaultData = new LinkedHashMap<>(Map.of("SMALL", 60, "MEDIUM", 100, "BIG", 160, "RARE", 300));
    /** What a layer before the vault pays. */
    private int layerData = 25;
    /** Added per right answer in a row, up to {@link #streakCap} of them. */
    private int streakData = 5;
    private int streakCap = 5;
    private int stealPercent = 20;
    /** How long an attacked player has to type the block code. */
    private int defendMs = 10_000;
    /** After an attack, blocked or not, nobody can attack this player for so long. */
    private int immuneMs = 20_000;
    private int blockBonus = 30;
    /** How many classmates an attack offers to pick from. */
    private int targetChoices = 4;
    /** In the last stretch of the match every gain is doubled, so the board can still turn. */
    private int rushMs = 60_000;
    private int requeueAfter = 3;
    private int countdownMs = 3000;
    private int maxOpenRooms = 200;

    public int vaultWeight(String kind) {
        return vaultWeights.getOrDefault(kind, 0);
    }

    public int vaultDataOf(String kind) {
        return vaultData.getOrDefault(kind, 0);
    }

    public Map<String, Integer> getVaultWeights() { return vaultWeights; }
    public void setVaultWeights(Map<String, Integer> vaultWeights) { this.vaultWeights = vaultWeights; }
    public Map<String, Integer> getVaultData() { return vaultData; }
    public void setVaultData(Map<String, Integer> vaultData) { this.vaultData = vaultData; }
    public int getLayerData() { return layerData; }
    public void setLayerData(int layerData) { this.layerData = layerData; }
    public int getStreakData() { return streakData; }
    public void setStreakData(int streakData) { this.streakData = streakData; }
    public int getStreakCap() { return streakCap; }
    public void setStreakCap(int streakCap) { this.streakCap = streakCap; }
    public int getStealPercent() { return stealPercent; }
    public void setStealPercent(int stealPercent) { this.stealPercent = stealPercent; }
    public int getDefendMs() { return defendMs; }
    public void setDefendMs(int defendMs) { this.defendMs = defendMs; }
    public int getImmuneMs() { return immuneMs; }
    public void setImmuneMs(int immuneMs) { this.immuneMs = immuneMs; }
    public int getBlockBonus() { return blockBonus; }
    public void setBlockBonus(int blockBonus) { this.blockBonus = blockBonus; }
    public int getTargetChoices() { return targetChoices; }
    public void setTargetChoices(int targetChoices) { this.targetChoices = targetChoices; }
    public int getRushMs() { return rushMs; }
    public void setRushMs(int rushMs) { this.rushMs = rushMs; }
    public int getRequeueAfter() { return requeueAfter; }
    public void setRequeueAfter(int requeueAfter) { this.requeueAfter = requeueAfter; }
    public int getCountdownMs() { return countdownMs; }
    public void setCountdownMs(int countdownMs) { this.countdownMs = countdownMs; }
    public int getMaxOpenRooms() { return maxOpenRooms; }
    public void setMaxOpenRooms(int maxOpenRooms) { this.maxOpenRooms = maxOpenRooms; }
}
