package ma.emsi.internova.controller;

import com.sun.jna.NativeLibrary;
import com.sun.jna.ptr.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import javafx.stage.*;
import javafx.scene.Scene;
import javafx.scene.input.*;
import javafx.geometry.Pos;
import java.util.*;
import java.util.prefs.Preferences;
import ma.emsi.internova.service.AuthService;
import ma.emsi.internova.config.DatabaseConnection;
import ma.emsi.internova.util.PasswordUtil;
import ma.emsi.internova.validation.PasswordValidator;
import javafx.fxml.FXMLLoader;
import javafx.scene.image.ImageView;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import javafx.scene.text.Font;

public class LoginController {
    @FXML private HBox root, mailBox, passBox;
    @FXML private VBox photo, form;
    @FXML private TextField email, clear;
    @FXML private PasswordField secret;
    @FXML private Button eye, submit;
    @FXML private SVGPath icon;
    @FXML private CheckBox remember;
    @FXML private ProgressIndicator spinner;
    @FXML private Label message;
    @FXML private ImageView campus, upper, lower;
    @FXML private Region gold;
    @FXML private Region topGap;
    @FXML private StackPane feedback;
    @FXML private ScrollPane scroll;
    @FXML private SVGPath arrow;
    private String outline;

    // Keep all sizing local to the login root, including after logout.
    private void layoutLogin() {
        double width=root.getWidth(), height=root.getHeight();
        if(width<=0 || height<=0)return;
        boolean split=width>=850;
        photo.setVisible(split);
        gold.setVisible(split);
        double left=split?Math.round(Math.min(width*907/1586,width-419)):0;
        photo.setPrefWidth(left);
        photo.setMaxWidth(left);
        campus.setFitWidth(left);
        campus.setFitHeight(height);
        double right=width-left-(split?2:0);
        double scale=Math.min(1.35,Math.min((right-34)/526,
                Math.max(.70,Math.min(right/677,height/992))));
        scale=Math.max(.55,scale);
        double shortage=Math.max(0,992-height/scale);
        topGap.setPrefHeight(155-Math.min(65,shortage));
        feedback.setPrefHeight(96-Math.min(28,Math.max(0,shortage-65)));
        form.setScaleX(scale);
        form.setScaleY(scale);
        upper.setFitWidth((181-Math.min(65,shortage))*scale);
        lower.setFitWidth((166-Math.min(52,shortage))*scale);
    }
    private final Preferences prefs = Preferences.userNodeForPackage(LoginController.class);

    // A null value removes the item. Lookup is performed only after explicit selection.
    String vault(String mail,String value,boolean read){
        var k=NativeLibrary.getInstance("/System/Library/Frameworks/Security.framework/Security");
        var release=NativeLibrary.getInstance("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation").getFunction("CFRelease");
        byte[] s="ma.emsi.internova.login".getBytes(UTF_8),m=mail.getBytes(UTF_8);
        var n=new IntByReference();var data=new PointerByReference();var item=new PointerByReference();
        byte[] bytes=null;
        try{
            int rc=k.getFunction("SecKeychainFindGenericPassword").invokeInt(new Object[]{null,s.length,s,m.length,m,read?n:null,read?data:null,item});
            if(read){
                if(rc!=0)throw new IllegalStateException();
                bytes=data.getValue().getByteArray(0,n.getValue());
                return new String(bytes,UTF_8);
            }
            if(value!=null)bytes=value.getBytes(UTF_8);
            if(rc==-25300){
                if(bytes==null)return "";
                rc=k.getFunction("SecKeychainAddGenericPassword").invokeInt(new Object[]{null,s.length,s,m.length,m,bytes.length,bytes,null});
            }else if(rc==0){
                rc=bytes==null?k.getFunction("SecKeychainItemDelete").invokeInt(new Object[]{item.getValue()}):
                    k.getFunction("SecKeychainItemModifyAttributesAndData").invokeInt(new Object[]{item.getValue(),null,bytes.length,bytes});
            }
            if(rc!=0)throw new IllegalStateException();
            return "";
        }finally{
            if(bytes!=null)Arrays.fill(bytes,(byte)0);
            if(data.getValue()!=null)k.getFunction("SecKeychainItemFreeContent").invokeInt(new Object[]{null,data.getValue()});
            if(item.getValue()!=null)release.invokeVoid(new Object[]{item.getValue()});
        }
    }
    Preferences accounts=prefs.node("savedLogins");
    final ContextMenu choices=new ContextMenu();
    String address(){return email.getText().strip().toLowerCase(Locale.ROOT);}
    String key(String m){return UUID.nameUUIDFromBytes(m.getBytes(UTF_8)).toString();}
    boolean known(String m){return !m.isEmpty()&&accounts.get(key(m),"").startsWith(m+"\n");}
    void setupAccounts(){
        email.setText(prefs.get("demoEmail",""));
        
        remember.setTooltip(new Tooltip("Enregistrer le mot de passe dans le trousseau de ce Mac après connexion."));
        remember.setSelected(known(address()));
        var arrow=new Button();
        arrow.setAccessibleText("Comptes enregistrés");
        var chevron=new SVGPath();
        chevron.setContent("M0 0 L7 7 L14 0");
        arrow.setGraphic(chevron);
        mailBox.getChildren().add(arrow);
        arrow.setOnAction(e->menu());
        email.setOnMouseClicked(e->{if(e.getButton()==MouseButton.PRIMARY)menu();});
        email.setOnKeyPressed(e->{if(e.getCode()==KeyCode.DOWN){e.consume();menu();}});
        email.textProperty().addListener((o,a,b)->{
            choices.hide();secret.clear();showPassword(false);
            if(known(address()))remember.setSelected(true);
            else if(known(a.strip().toLowerCase(Locale.ROOT)))remember.setSelected(false);
        });
        remember.setOnAction(e->{if(!remember.isSelected()&&known(address()))forget(address());});
    }
    void menu(){
        choices.getItems().clear();
        var erase=new Menu("Oublier un compte…");
        try{
            for(String id:accounts.keys()){
                String[] v=accounts.get(id,"").split("\n",2);if(v.length!=2)continue;
                String role=switch(v[1]){case "ETUDIANT"->"Étudiant";case "ENTREPRISE"->"Entreprise";default->"Responsable";};
                var pick=new MenuItem(role+"   ·   "+v[0]);pick.setOnAction(e->select(v[0]));
                choices.getItems().add(pick);
                var del=new MenuItem(v[0]);del.setOnAction(e->forget(v[0]));erase.getItems().add(del);
            }
        }catch(Exception ex){notice("Liste indisponible. Saisissez vos identifiants.");return;}
        if(choices.getItems().isEmpty()){notice("Cochez « Se souvenir de moi » puis connectez-vous.");return;}
        var other=new MenuItem("Autre compte");other.setOnAction(e->{email.clear();secret.clear();remember.setSelected(false);email.requestFocus();});
        choices.getItems().addAll(new SeparatorMenuItem(),other,erase);
        choices.show(mailBox,javafx.geometry.Side.BOTTOM,0,2);
    }
    void access(String mail,boolean read){
        busy(true);submit.setText("Trousseau du Mac…");
        Thread.startVirtualThread(()->{
            try{String value=vault(mail,null,read);
                Platform.runLater(()->{
                    busy(false);
                    if(read){if(mail.equals(address())){secret.setText(value);submit.requestFocus();}}
                    else{
                        accounts.remove(key(mail));if(mail.equals(prefs.get("demoEmail","")))prefs.remove("demoEmail");
                        if(address().equals(mail)){email.clear();remember.setSelected(false);}
                        notice("Compte oublié sur ce Mac.");
                    }
                });
            }catch(RuntimeException|LinkageError ex){Platform.runLater(()->{busy(false);remember.setSelected(known(address()));notice("Trousseau indisponible. Réessayez ou saisissez le mot de passe.");});}
        });
    }
    void select(String mail){
        email.setText(mail);secret.clear();showPassword(false);notice("");remember.setSelected(true);access(mail,true);
    }
    void forget(String mail){if(address().equals(mail))secret.clear();access(mail,false);}
    boolean storeLogin(String mail,String pass,String role){
        try{vault(mail,pass,false);accounts.put(key(mail),mail+"\n"+role);return true;}
        catch(RuntimeException|LinkageError ex){return false;}
    }
    @FXML private void initialize() {
        setupAccounts();
        clear.textProperty().bindBidirectional(secret.textProperty());
        outline = icon.getContent();
        eye.setTooltip(new Tooltip(eye.getAccessibleText()));
        PseudoClass active = PseudoClass.getPseudoClass("active");
        email.focusedProperty().addListener((o,a,b) -> mailBox.pseudoClassStateChanged(active,b));
        for (TextField field : List.of(clear,secret))
            field.focusedProperty().addListener((o,a,b) -> passBox.pseudoClassStateChanged(active,b));
        for(String face:List.of("Sans-Regular","Serif-Regular","Serif-Italic","Serif-Bold"))
            Font.loadFont(getClass().getResource("/responsable/Liberation"+face+".ttf").toExternalForm(),18);
        photo.managedProperty().bind(photo.visibleProperty());
        gold.managedProperty().bind(gold.visibleProperty());
        arrow.visibleProperty().bind(spinner.visibleProperty().not());
        root.widthProperty().addListener(o->layoutLogin());
        root.heightProperty().addListener(o->layoutLogin());
        root.sceneProperty().addListener((o,old,scene)->{
            if(scene!=null)scroll.setVvalue(0);
        });
        Platform.runLater(email::requestFocus);
    }

    private void showPassword(boolean visible) {
        clear.setVisible(visible);
        clear.setManaged(visible);
        secret.setVisible(!visible);
        secret.setManaged(!visible);
        icon.setContent(outline + (visible ? " M1 1 L19 19" : ""));
        eye.setAccessibleText(visible ? "Masquer le mot de passe" : "Afficher le mot de passe");
        eye.getTooltip().setText(eye.getAccessibleText());
    }
    @FXML private void toggle() {
        TextField from=clear.isVisible()?clear:secret;
        int anchor=from.getAnchor(), cursor=from.getCaretPosition();
        showPassword(!clear.isVisible());
        TextField to=clear.isVisible()?clear:secret;
        to.requestFocus();
        to.selectRange(anchor,cursor);
    }
    @FXML private void next() {
        TextField field = clear.isVisible() ? clear : secret;
        field.requestFocus();
        field.end();
    }
    private void notice(String text) {
        message.getStyleClass().remove("success");
        message.setText(text);
        message.setManaged(!text.isEmpty());
        message.setVisible(!text.isEmpty());
        if(!text.isEmpty() && !text.startsWith("Cochez") && scroll.getViewportBounds().getHeight()<form.getHeight()*form.getScaleY())
            scroll.setVvalue(1);
    }
    private void info(String title,String text) {
        popup(title,text,null,false);
    }
    private void success(String title,String text,String code) {
        message.getStyleClass().add("success");
        popup(title,text,code,true);
    }
    private void popup(String title,String text,String code,boolean ok) {
        Stage dialog = new Stage(StageStyle.UNDECORATED);
        dialog.initOwner(root.getScene().getWindow());
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle("Internova — " + title);
        VBox box = new VBox(14);
        box.getStyleClass().add("popup-card");
        box.setAlignment(Pos.CENTER);
        Label brand = new Label("Internova");
        brand.getStyleClass().add("wordmark");
        SVGPath mark = new SVGPath();
        mark.setContent(ok ? "M1 10 L8 17 L22 2" : "M10 1 V3 M10 8 V20");
        StackPane badge = new StackPane(mark);
        badge.getStyleClass().add(ok ? "check-badge" : "info-badge");
        Label heading = new Label(title);
        heading.getStyleClass().add(ok ? "success-heading" : "info-heading");
        Label body = new Label(text);
        body.setWrapText(true);
        body.getStyleClass().add("popup-body");
        box.getChildren().addAll(brand,badge,heading,body);
        if (code!=null) {
            TextField value = new TextField(code);
            value.setEditable(false);
            value.setAccessibleText("Code de secours");
            value.getStyleClass().add("backup");
            Button copy = new Button("Copier le code");
            copy.setId("copyCode");
            copy.setOnAction(e -> {
                boolean copied;
                try {
                    ClipboardContent data = new ClipboardContent();
                    data.putString(code);
                    copied = Clipboard.getSystemClipboard().setContent(data);
                } catch (RuntimeException ex) { copied = false; }
                copy.setText(copied ? "Code copié ✓" : "Appuyez sur ⌘C");
                if (!copied) { value.requestFocus(); value.selectAll(); }
            });
            HBox row = new HBox(8,value,copy);
            HBox.setHgrow(value,Priority.ALWAYS);
            value.setPrefColumnCount(13);
            value.setMinWidth(0);
            copy.setMinWidth(Region.USE_PREF_SIZE);
            box.getChildren().add(row);
        }
        Button done = new Button(code==null ? "Fermer" : "J’ai noté mon code");
        done.setId("done");
        done.setDefaultButton(true);
        done.setMaxWidth(Double.MAX_VALUE);
        done.getStyleClass().add("primary");
        done.setOnAction(e -> dialog.close());
        box.getChildren().add(done);
        Scene scene = new Scene(box);
        scene.getStylesheets().add(getClass().getResource("/css/login.css").toExternalForm());
        scene.setOnKeyPressed(e -> { if (e.getCode()==KeyCode.ESCAPE) dialog.close(); });
        dialog.setScene(scene);
        dialog.setOnShown(e -> done.requestFocus());
        dialog.showAndWait();
    }
    @FXML private void register(){
        try {
            var loader = new FXMLLoader(getClass().getResource("/fxml/auth/register.fxml"));
            HBox page = loader.load();
            RegisterController controller = loader.getController();
            Scene scene = root.getScene();
            Stage stage = (Stage)scene.getWindow();
            controller.onReturn = mail -> {
                scene.setRoot(root);
                stage.setTitle("Internova — Connexion");
                if(mail!=null){
                    email.setText(mail);
                    notice("Compte créé. Connectez-vous pour obtenir votre code de secours.");
                    message.getStyleClass().add("success");
                    next();
                }
            };
            showPassword(false); secret.clear(); notice("");
            stage.setTitle("Internova — Inscription");
            scene.setRoot(page);
        } catch(Exception ex){
            ex.printStackTrace();
            notice("Impossible d’ouvrir le formulaire. Vérifiez register.fxml.");
        }
    }
    @FXML private void login(){ verify(null); }
    @FXML private void forgot(){
        if(email.getText().isBlank() || secret.getText().isBlank()){
            notice("Saisissez votre e-mail et votre nouveau mot de passe puis cliquez à nouveau ici."); return;
        }
        showPassword(false);
        var dialog = new TextInputDialog();
        dialog.initOwner(root.getScene().getWindow());
        dialog.setTitle("Internova — Récupération");
        dialog.setHeaderText("Remplacer le mot de passe par celui que vous venez de saisir ?");
        dialog.setContentText("Code de secours");
        dialog.showAndWait().ifPresent(code -> verify(code.strip()));
    }
    private record Result(String title, String text, String code, String adresse, String role) {}

    private void ouvrirDashboard(String adresse, String role) {
        try {
            Scene scene = root.getScene();
            Stage stage = (Stage) scene.getWindow();
            Runnable retour = () -> {
                scene.setRoot(root);
                stage.setTitle("Internova — Connexion");
                secret.clear();
                showPassword(false);
                notice("");
                email.clear();remember.setSelected(false);
                email.requestFocus();
            };
            if("RESPONSABLE".equals(role)){
                scene.setRoot(new ResponsableController().open(adresse,retour));
                stage.setTitle("Internova — Espace responsable");return;
            }
            if("ENTREPRISE".equals(role)){
                var espace=new EntrepriseController();
                scene.setRoot(espace.open(adresse,retour));
                stage.setTitle("Internova — Espace entreprise");
                return;
            }
            var loader = new FXMLLoader(getClass().getResource("/fxml/etudiant/dashboard.fxml"));
            BorderPane page = loader.load();
            DashboardEtudiantController dashboard = loader.getController();
            dashboard.ouvrirSession(adresse,retour);
            scene.setRoot(page);
            stage.setTitle("Internova — Espace étudiant");
        } catch (Exception ex) {
            ex.printStackTrace();
            notice("Impossible d’ouvrir le dashboard. Vérifiez la console Eclipse.");
        }
    }

    private void verify(String code){
        if(form.isDisabled()) return;
        String mail=email.getText().strip().toLowerCase(Locale.ROOT), pass=secret.getText();
        if(mail.isBlank() || pass.isBlank()){ notice("Renseignez les deux champs."); return; }
        boolean saveHere=remember.isSelected();
        var failed=new java.util.concurrent.atomic.AtomicBoolean();
        Task<Result> task = new Task<>(){
            protected Result call() throws Exception {
                if(code!=null){
                    String problem=PasswordValidator.getError(pass);
                    if(problem!=null && !problem.isBlank()) throw new IllegalArgumentException(problem);
                    String replacement=recovery(mail,pass,code);
                    if(replacement==null) return null;
                    if(known(mail)&&!storeLogin(mail,pass,accounts.get(key(mail),"").split("\n",2)[1]))failed.set(true);
                    return new Result("Mot de passe modifié","Conservez votre nouveau code de secours.",replacement,null,null);
                }
                var user=new AuthService().connecter(mail,pass);
                if(user.isEmpty()) return null;
                String role = String.valueOf(user.get().getRole());
                String adresse = Set.of("ETUDIANT","ENTREPRISE","RESPONSABLE").contains(role) ? mail : null;
                String backup=recovery(mail,null,null);
                if(saveHere&&adresse!=null&&!storeLogin(mail,pass,role))failed.set(true);
                return new Result("Bienvenue sur Internova","Connexion réussie · "+user.get().getRole()
                    +(backup==null ? "" : "\nConservez ce code de secours en lieu sûr."),backup,adresse,role);
            }
        };
        notice(""); showPassword(false); secret.clear(); busy(true);
        task.setOnFailed(e -> {
            busy(false);
            var ex=task.getException();
            notice(ex instanceof IllegalArgumentException ? ex.getMessage() : "Opération impossible. Vérifiez la connexion MySQL.");
        });
        task.setOnSucceeded(e -> {
            busy(false);
            Result r=task.getValue();
            if(r==null){ notice(code==null ? "E-mail ou mot de passe incorrect, ou compte désactivé." : "Adresse ou code incorrect."); return; }
            if(failed.get())info("Trousseau du Mac","Le mot de passe n’a pas pu être enregistré sur ce Mac. La connexion manuelle reste disponible.");
            else if(code==null && saveHere)prefs.remove("demoEmail");
            if (r.adresse() != null) {
                if (r.code() != null) success(r.title(), r.text(), r.code());
                ouvrirDashboard(r.adresse(),r.role());
            } else {
                notice(r.title());
                success(r.title(), r.text(), r.code());
                next();
            }
        });
        Thread.startVirtualThread(task);
    }
    private String recovery(String mail,String pass,String code) throws Exception {
        try(var cn=DatabaseConnection.getConnection()){
            String old;
            try(var ps=cn.prepareStatement("SELECT code_secours_hash FROM utilisateurs WHERE email=? AND actif=1")){
                ps.setString(1,mail);
                try(var rs=ps.executeQuery()){
                    if(!rs.next()) return null;
                    old=rs.getString(1);
                }
            }
            boolean reset=code!=null;
            if(reset){
                if(old==null || code.isEmpty()) return null;
                String[] parts=old.split(":",2);
                if(parts.length!=2 || !PasswordUtil.verifyPassword(code.toCharArray(),parts[0],parts[1])) return null;
            } else if(old!=null) return null;
            String nextCode=UUID.randomUUID().toString();
            String salt=PasswordUtil.generateSalt();
            String encoded=salt+":"+PasswordUtil.hashPassword(nextCode.toCharArray(),salt);
            String sql=reset
                ? "UPDATE utilisateurs SET code_secours_hash=?,sel=?,mot_de_passe_hash=? WHERE email=? AND actif=1 AND CAST(code_secours_hash AS BINARY)=?"
                : "UPDATE utilisateurs SET code_secours_hash=? WHERE email=? AND actif=1 AND code_secours_hash IS NULL";
            try(var ps=cn.prepareStatement(sql)){
                ps.setString(1,encoded);
                if(reset){
                    String fresh=PasswordUtil.generateSalt();
                    ps.setString(2,fresh);
                    ps.setString(3,PasswordUtil.hashPassword(pass.toCharArray(),fresh));
                    ps.setString(4,mail); ps.setString(5,old);
                } else ps.setString(2,mail);
                return ps.executeUpdate()==1 ? nextCode : null;
            }
        }
    }
    private void busy(boolean value) {
        form.setDisable(value); spinner.setManaged(value); spinner.setVisible(value);
        submit.setText(value ? "Vérification…" : "Se connecter");
    }
    @FXML private void privacy(){ info("Confidentialité","Le profil est enregistré dans MySQL. Les adresses retenues restent sur ce Mac et les mots de passe dans son trousseau. Utilisez Oublier un compte pour les retirer."); }
    @FXML private void terms(){ info("Conditions","Projet pédagogique. Utilisez des données de test et gardez votre code de secours privé."); }
    @FXML private void help(){ info("Aide","Créez un profil puis connectez-vous. Conservez le code affiché à la première connexion. Pour changer de mot de passe, saisissez votre adresse et le nouveau mot de passe puis cliquez sur Mot de passe oublié."); }
}
