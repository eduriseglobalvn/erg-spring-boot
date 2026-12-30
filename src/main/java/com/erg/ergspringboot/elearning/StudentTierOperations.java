package com.erg.ergspringboot.elearning;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.AssignmentXpPreviewResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.SelfPracticeCatalogResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.SelfPracticeTopicResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.MyFramesResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankLpChangeResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.MyTierResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankBoardEntryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetEggResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentPetResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentWalletResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.WalletEventResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankHistoryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.TierTableRowResponse;
import com.erg.ergspringboot.elearning.internal.engagement.SelfPracticeTopicSettings;
import com.erg.ergspringboot.elearning.internal.engagement.StudentPetService;
import com.erg.ergspringboot.elearning.internal.engagement.StudentRankReader;
import com.erg.ergspringboot.elearning.internal.engagement.StudentThemeService;
import com.erg.ergspringboot.elearning.internal.engagement.StudentWalletService;
import com.erg.ergspringboot.elearning.internal.engagement.StudentTierJob;
import com.erg.ergspringboot.elearning.internal.engagement.StudentTierReader;
import java.util.List;
import org.springframework.stereotype.Service;

/** Module entry point of the student tiers and frames; every call is about the authenticated student only. */
@Service
public class StudentTierOperations {

    private final StudentTierReader tiers;
    private final StudentTierJob job;
    private final StudentRankReader ranks;
    private final StudentPetService pets;
    private final SelfPracticeTopicSettings practiceTopics;
    private final StudentThemeService themes;
    private final StudentWalletService wallets;

    public StudentTierOperations(StudentTierReader tiers, StudentTierJob job, StudentRankReader ranks, StudentPetService pets,
                                 SelfPracticeTopicSettings practiceTopics, StudentThemeService themes, StudentWalletService wallets) {
        this.wallets = wallets;
        this.themes = themes;
        this.practiceTopics = practiceTopics;
        this.ranks = ranks;
        this.pets = pets;
        this.tiers = tiers;
        this.job = job;
    }

    /** Admin trigger of the weekly tier update for one tenant; returns how many students were tiered. */
    public int runTierUpdate(String tenantId) {
        return job.runForTenant(tenantId);
    }

    public MyTierResponse myTier(String tenantId, String userId) {
        return tiers.myTier(tenantId, userId);
    }

    public List<TierTableRowResponse> tierTable(String tenantId, String userId, String weekStart) {
        return tiers.tierTable(tenantId, userId, weekStart);
    }

    public MyFramesResponse myFrames(String tenantId, String userId) {
        return tiers.myFrames(tenantId, userId);
    }

    public MyFramesResponse selectFrame(String tenantId, String userId, String tierKey) {
        return tiers.selectFrame(tenantId, userId, tierKey);
    }

    public boolean acknowledgeTierPromotion(String tenantId, String userId, String weekStart) {
        return tiers.acknowledgePromotion(tenantId, userId, weekStart);
    }

    public StudentRankResponse myRank(String tenantId, String userId) {
        return ranks.myRank(tenantId, userId);
    }

    public StudentRankHistoryResponse myRankHistory(String tenantId, String userId) {
        return ranks.myHistory(tenantId, userId);
    }

    public List<RankBoardEntryResponse> gradeRankBoard(String tenantId, String userId, Integer limit, String scope) {
        return ranks.gradeRankBoard(tenantId, userId, limit, scope);
    }

    public List<RankBoardEntryResponse> masterRankBoard(String tenantId, String userId, Integer limit) {
        return ranks.masterRankBoard(tenantId, userId, limit);
    }

    public AssignmentXpPreviewResponse assignmentXpPreview(String tenantId, String userId, String assignmentId) {
        return ranks.assignmentXpPreview(tenantId, userId, assignmentId);
    }

    public SelfPracticeCatalogResponse selfPracticeCatalog(String tenantId, String userId) {
        return ranks.selfPracticeCatalog(tenantId, userId);
    }

    public List<String> selfPracticePartQuestionIds(String tenantId, String userId, String quizId, int part) {
        return ranks.selfPracticePartQuestionIds(tenantId, userId, quizId, part);
    }

    /** Admin (BUG-050): every curriculum topic with its Tự ôn questions, parts and switch. */
    public List<SelfPracticeTopicResponse> selfPracticeTopics(String tenantId) {
        return practiceTopics.topics(tenantId);
    }

    public int setSelfPracticeTopicsVisible(String tenantId, List<String> topicIds, boolean visible) {
        return practiceTopics.setVisible(tenantId, topicIds, visible);
    }

    public List<RankLpChangeResponse> assignmentRankChanges(String tenantId, String userId, String assignmentId) {
        return ranks.assignmentRankChanges(tenantId, userId, assignmentId);
    }

    public boolean acknowledgeRankMove(String tenantId, String userId, String moveId) {
        return ranks.acknowledgeMove(tenantId, userId, moveId);
    }

    public StudentPetResponse myPet(String tenantId, String userId) {
        return pets.myPet(tenantId, userId);
    }

    public StudentPetResponse choosePet(String tenantId, String userId, String species, String name) {
        return pets.choose(tenantId, userId, species, name);
    }

    public PetEggResponse buyPetEgg(String tenantId, String userId, String offer) {
        return wallets.buyEgg(tenantId, userId, offer);
    }

    public StudentPetResponse incubatePetEgg(String tenantId, String userId, String eggId) {
        return pets.incubateEgg(tenantId, userId, eggId);
    }

    public StudentPetResponse openPetEgg(String tenantId, String userId, String eggId, String name) {
        return pets.openEgg(tenantId, userId, eggId, name);
    }

    public StudentPetResponse swapPets(String tenantId, String userId) {
        return pets.swap(tenantId, userId);
    }

    public StudentPetResponse raisePet(String tenantId, String userId, String petId) {
        return pets.raisePet(tenantId, userId, petId);
    }

    public StudentPetResponse showPet(String tenantId, String userId, String petId, boolean shown) {
        return pets.show(tenantId, userId, petId, shown);
    }

    public StudentPetResponse feedPet(String tenantId, String userId) {
        return pets.feed(tenantId, userId);
    }

    public StudentWalletResponse myWallet(String tenantId, String userId) {
        return wallets.myWallet(tenantId, userId);
    }

    public List<WalletEventResponse> myWalletHistory(String tenantId, String userId) {
        return wallets.myWalletHistory(tenantId, userId);
    }

    public StudentWalletResponse buyPetItem(String tenantId, String userId, String item) {
        return wallets.buy(tenantId, userId, item);
    }

    public StudentWalletResponse wearPetItems(String tenantId, String userId, List<String> items) {
        return wallets.wear(tenantId, userId, items);
    }

    public String myTheme(String tenantId, String userId) {
        return themes.myTheme(tenantId, userId);
    }

    public String setMyTheme(String tenantId, String userId, String theme) {
        return themes.setTheme(tenantId, userId, theme);
    }
}
