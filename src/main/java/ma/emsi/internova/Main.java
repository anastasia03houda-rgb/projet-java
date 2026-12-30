package ma.emsi.internova;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class Main extends Application {
    @Override public void start(Stage stage) throws Exception {
        Scene scene = new Scene(FXMLLoader.load(Main.class.getResource("/fxml/auth/login.fxml")),1100,700);
        stage.setTitle("Internova — Connexion");
        stage.setMinWidth(460);
        stage.setMinHeight(420);
        stage.setScene(scene);
        stage.show();
    }
    public static void main(String[] args) { launch(args); }
}
