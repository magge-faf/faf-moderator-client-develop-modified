package com.faforever.moderatorclient.ui.domain;

import com.faforever.commons.api.dto.BanLevel;
import com.faforever.commons.api.dto.BanStatus;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.ObservableSet;

import java.time.OffsetDateTime;

/**
 * All loaded reports together hold many thousand players, most of them only ever shown by name. What few players
 * need is therefore created on first use. Those accessors are synchronized as background tasks read players too.
 */
public class PlayerFX extends AbstractEntityFX {

    private final StringProperty login;
    private final StringProperty email;
    private final StringProperty userAgent;
    private final StringProperty recentIpAddress;
    private final ObjectProperty<OffsetDateTime> lastLogin;
    private StringProperty representation;
    private ObservableSet<UniqueIdAssignmentFx> uniqueIdAssignments;
    private ObservableSet<AccountLinkFx> accountLinks;
    private ObservableList<NameRecordFX> names;
    private ObservableList<BanInfoFX> bans;
    private ObservableList<AvatarAssignmentFX> avatarAssignments;

    public PlayerFX() {
        login = new SimpleStringProperty();
        email = new SimpleStringProperty();
        userAgent = new SimpleStringProperty();
        recentIpAddress = new SimpleStringProperty();
        lastLogin = new SimpleObjectProperty<>();
    }

    public String getLogin() {
        return login.get();
    }

    public void setLogin(String login) {
        this.login.set(login);
    }

    public StringProperty loginProperty() {
        return login;
    }

    public String getEmail() {
        return email.get();
    }

    public void setEmail(String email) {
        this.email.set(email);
    }

    public StringProperty emailProperty() {
        return email;
    }

    public String getUserAgent() {
        return userAgent.get();
    }

    public void setUserAgent(String userAgent) {
        this.userAgent.set(userAgent);
    }

    public StringProperty userAgentProperty() {
        return userAgent;
    }

    public String getRecentIpAddress() {
        return recentIpAddress.get();
    }



    public void setRecentIpAddress(String recentIpAddress) {
        this.recentIpAddress.set(recentIpAddress);
    }

    public StringProperty recentIpAddressProperty() {
        return recentIpAddress;
    }

    public String getRepresentation() {
        return getLogin() + " [id " + getId() + "]";
    }

    public synchronized StringProperty representationProperty() {
        if (representation == null) {
            representation = new SimpleStringProperty();
            representation.bind(Bindings.concat(login, " [id ", idProperty(), "]"));
        }
        return representation;
    }

    public synchronized ObservableList<NameRecordFX> getNames() {
        if (names == null) {
            names = FXCollections.observableArrayList();
        }
        return names;
    }

    public synchronized void setNames(ObservableList<NameRecordFX> nameRecordFXObservableList) {
        if (names != null) {
            names.clear();
        }
        if (nameRecordFXObservableList != null && !nameRecordFXObservableList.isEmpty()) {
            getNames().addAll(nameRecordFXObservableList);
        }
    }

    public synchronized ObservableSet<UniqueIdAssignmentFx> getUniqueIdAssignments() {
        if (uniqueIdAssignments == null) {
            uniqueIdAssignments = FXCollections.observableSet();
        }
        return uniqueIdAssignments;
    }

    public synchronized void setUniqueIdAssignments(ObservableSet<UniqueIdAssignmentFx> uniqueIdAssignmentsList) {
        if (uniqueIdAssignments != null) {
            uniqueIdAssignments.clear();
        }
        if (uniqueIdAssignmentsList != null && !uniqueIdAssignmentsList.isEmpty()) {
            getUniqueIdAssignments().addAll(uniqueIdAssignmentsList);
        }
    }

    public synchronized ObservableSet<AccountLinkFx> getAccountLinks() {
        if (accountLinks == null) {
            accountLinks = FXCollections.observableSet();
        }
        return accountLinks;
    }

    public synchronized void setAccountLinks(ObservableSet<AccountLinkFx> accountLinkFxObservableList) {
        if (accountLinks != null) {
            accountLinks.clear();
        }
        if (accountLinkFxObservableList != null && !accountLinkFxObservableList.isEmpty()) {
            getAccountLinks().addAll(accountLinkFxObservableList);
        }
    }

    public synchronized ObservableList<BanInfoFX> getBans() {
        if (bans == null) {
            bans = FXCollections.observableArrayList();
        }
        return bans;
    }

    public synchronized void setBans(ObservableList<BanInfoFX> banInfoFXObservableList) {
        if (bans != null) {
            bans.clear();
        }
        if (banInfoFXObservableList != null && !banInfoFXObservableList.isEmpty()) {
            getBans().addAll(banInfoFXObservableList);
        }
    }

    public synchronized ObservableList<AvatarAssignmentFX> getAvatarAssignments() {
        if (avatarAssignments == null) {
            avatarAssignments = FXCollections.observableArrayList();
        }
        return avatarAssignments;
    }

    public synchronized void setAvatarAssignments(ObservableList<AvatarAssignmentFX> avatarAssignmentFXObservableList) {
        if (avatarAssignments != null) {
            avatarAssignments.clear();
        }
        if (avatarAssignmentFXObservableList != null && !avatarAssignmentFXObservableList.isEmpty()) {
            getAvatarAssignments().addAll(avatarAssignmentFXObservableList);
        }
    }

    public boolean isBannedGlobally() {
        return getBans().stream()
                .anyMatch(banInfoFX -> banInfoFX.getBanStatus() == BanStatus.BANNED && banInfoFX.getLevel() == BanLevel.GLOBAL);
    }

    public OffsetDateTime getLastLogin() {
        return lastLogin.get();
    }

    public void setLastLogin(OffsetDateTime lastLogin) {
        this.lastLogin.set(lastLogin);
    }

    public ObjectProperty<OffsetDateTime> lastLoginProperty() {
        return lastLogin;
    }
}
