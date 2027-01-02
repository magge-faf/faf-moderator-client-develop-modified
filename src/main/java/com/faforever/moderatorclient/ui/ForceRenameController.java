package com.faforever.moderatorclient.ui;

import com.faforever.commons.api.dto.ApiException;
import com.faforever.moderatorclient.api.domain.UserService;
import com.faforever.moderatorclient.ui.domain.PlayerFX;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Stage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

@Slf4j
@Component
@RequiredArgsConstructor
public class ForceRenameController implements Controller<Parent> {

    private final UserService userService;

    private PlayerFX player;

    public GridPane root;
    public TextField newNameTextField;
    public Label oldNameLabel;
    public Label errorLabel;

    public void initialize() {
        errorLabel.managedProperty().bind(errorLabel.visibleProperty());
        errorLabel.setVisible(false);
        newNameTextField.textProperty().addListener((observable, oldValue, newValue) -> errorLabel.setVisible(false));
    }

    @Override
    public Parent getRoot() {
        return root;
    }

    public void close() {
        ((Stage) root.getScene().getWindow()).close();
    }

    public void submit() {
        errorLabel.setVisible(false);
        try {
            userService.updatePlayer(player.getId(), newNameTextField.getText());
        } catch (ApiException e) {
            // JsonApiErrorHandler already logged the status and the redacted response.
            String reason = e.getMessage();
            showError(reason == null || reason.isBlank() ? "The API rejected this username." : reason);
            return;
        } catch (RestClientException e) {
            log.error("Force rename of player {} failed", player.getId(), e);
            showError("The rename failed. See the error dialog for details.");
            return;
        }
        close();
    }

    private void showError(String message) {
        errorLabel.setText(message);
        errorLabel.setVisible(true);
        root.getScene().getWindow().sizeToScene();
        newNameTextField.requestFocus();
    }

    public void setPlayer(PlayerFX player) {
        this.player = player;
        oldNameLabel.setText(player.getLogin());
    }
}
