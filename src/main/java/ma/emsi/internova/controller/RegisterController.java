package ma.emsi.internova.controller;

import javafx.concurrent.Task;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.function.Consumer;
import ma.emsi.internova.service.InscriptionService;

public class RegisterController {
    @FXML private HBox root;
    @FXML private VBox photo,form,stud,ent;
    @FXML private Label headline,error;
    @FXML private Button student,company,save;
    @FXML private TextField nom,prenom,ecole,filiere,raison,secteur,ville,email,plain,repeat;
    @FXML private PasswordField pwd,confirm;
    @FXML private CheckBox show;
    Consumer<String> onReturn;

    @FXML private void initialize() {
        photo.visibleProperty().bind(root.widthProperty().greaterThanOrEqualTo(960)
                .and(root.heightProperty().greaterThanOrEqualTo(520)));
        photo.managedProperty().bind(photo.visibleProperty());
        photo.prefWidthProperty().bind(root.widthProperty().multiply(0.47));
        error.managedProperty().bind(error.textProperty().isNotEmpty());
        pair(pwd,plain);
        pair(confirm,repeat);
        studentMode();
    }
    private void pair(PasswordField hidden,TextField shown) {
        shown.textProperty().bindBidirectional(hidden.textProperty());
        shown.visibleProperty().bind(show.selectedProperty());
        hidden.visibleProperty().bind(show.selectedProperty().not());
    }
    @FXML private void studentMode(){ mode(true); }
    @FXML private void companyMode(){ mode(false); }
    private void mode(boolean s) {
        stud.setVisible(s); stud.setManaged(s);
        ent.setVisible(!s); ent.setManaged(!s);
        var chosen = PseudoClass.getPseudoClass("chosen");
        student.pseudoClassStateChanged(chosen,s);
        company.pseudoClassStateChanged(chosen,!s);
        headline.setText(s ? "Trouvez votre prochain stage." : "Rencontrez vos futurs stagiaires.");
        error.setText("");
    }
    @FXML private void back(){ onReturn.accept(null); }
    @FXML private void create() {
        if(form.isDisabled()) return;
        boolean s = stud.isManaged();
        var fields = s ? new TextField[]{nom,prenom,ecole,filiere,email}
                       : new TextField[]{raison,secteur,ville,email};
        for(var f: fields) if(f.getText().isBlank()){
            error.setText("Champ obligatoire · " + f.getPromptText());
            f.requestFocus(); return;
        }
        String mail = email.getText().strip().toLowerCase(java.util.Locale.ROOT);
        String pass = pwd.getText();
        if(pass.isBlank() || !pass.equals(confirm.getText())){
            error.setText("Saisissez deux mots de passe identiques."); return;
        }
        String a=fields[0].getText().strip(), b=fields[1].getText().strip();
        String c=fields[2].getText().strip(), d=filiere.getText().strip();
        Task<Long> task = new Task<>(){
            protected Long call() throws Exception {
                var service = new InscriptionService();
                return s ? service.inscrireEtudiant(mail,pass,a,b,c,d)
                         : service.inscrireEntreprise(mail,pass,a,b,c);
            }
        };
        show.setSelected(false);
        error.setText(""); form.setDisable(true); save.setText("Création…");
        task.setOnSucceeded(e -> {pwd.clear(); confirm.clear(); onReturn.accept(mail);});
        task.setOnFailed(e -> {
            form.setDisable(false); save.setText("Créer mon compte");
            var ex=task.getException();
            if(ex instanceof IllegalArgumentException) error.setText(ex.getMessage());
            else if(ex instanceof java.sql.SQLException sql && sql.getErrorCode()==1062)
                error.setText("Cette adresse est déjà utilisée.");
            else error.setText("Inscription impossible. Vérifiez MySQL et les champs saisis.");
        });
        Thread.startVirtualThread(task);
    }
}
