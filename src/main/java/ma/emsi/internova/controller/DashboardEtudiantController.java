package ma.emsi.internova.controller;

import java.sql.*;
import javafx.geometry.Pos;
import ma.emsi.internova.util.PasswordUtil;
import ma.emsi.internova.validation.PasswordValidator;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.prefs.Preferences;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.*;
import javafx.stage.FileChooser;
import ma.emsi.internova.config.DatabaseConnection;

public class DashboardEtudiantController {
    @FXML private Button btnAccueil,btnOffres,btnCandidatures,btnFavoris,btnEntretiens,btnProfil,
        btnParametres,btnDeconnexion,btnNotifications,btnMenuProfil,btnExplorer,btnVoirToutes,
        btnMoisPrecedent,btnMoisSuivant;
    @FXML private Hyperlink btnCV;
    @FXML private TextField searchField;
    @FXML private Label lblProgression,lblInitiales,lblNomProfil,lblBienvenue,lblSousTitre,
        lblNbOffres,lblNbCandidatures,lblNbFavoris,lblNbEntretiens,lblMois,lblEntrepriseEntretien,lblDetailsEntretien;
    @FXML private Arc profileArc;
    @FXML private Circle notificationDot;
    @FXML private BorderPane mainArea;
    @FXML private ScrollPane dashboardScroll;
    @FXML private VBox offresContainer,interviewCard;
    @FXML private GridPane calendarGrid;
    private YearMonth month=YearMonth.now();
    private Button current;
    private String mail;
    private boolean closed;
    private Preferences prefs;
    private static class Row extends HashMap<String,String> {
        private static final long serialVersionUID=1;
        String s(String k){return getOrDefault(k,"");}
    }
    private record Data(Row student,List<Row> offers,List<Row> applications,List<Row> notes,List<Row> events,Map<String,List<String>> skills){}
    private Data data;
    private static PreparedStatement prepare(Connection c,String sql,Object... args)throws SQLException{
        var p=c.prepareStatement(sql);
        for(int i=0;i<args.length;i++) p.setObject(i+1,args[i]);
        return p;
    }
    private static List<Row> query(Connection c,String sql,Object... args)throws SQLException{
        List<Row> rows=new ArrayList<>();
        try(var p=prepare(c,sql,args);var r=p.executeQuery()){
            var m=r.getMetaData();
            while(r.next()){
                Row row=new Row();
                for(int i=1;i<=m.getColumnCount();i++)
                    row.put(m.getColumnLabel(i),Objects.toString(r.getString(i),""));
                rows.add(row);
            }
        }
        return rows;
    }
    private static void update(Connection c,String sql,Object... args)throws SQLException{
        try(var p=prepare(c,sql,args)){
            if(p.executeUpdate()!=1) throw new SQLException("Aucune ligne modifiée");
        }
    }
    private Data read(Connection c)throws SQLException{
        var students=query(c,"SELECT e.* FROM etudiants e JOIN utilisateurs u ON u.id=e.utilisateur_id WHERE u.email=? AND u.actif=1 AND u.role='ETUDIANT'",mail);
        if(students.size()!=1) throw new SQLException("Profil étudiant introuvable");
        var s=students.getFirst();
        String fk="entreprise_id";
        var keys=query(c,"SELECT COLUMN_NAME AS cle FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='offres' AND REFERENCED_TABLE_NAME='entreprises'");
        if(!keys.isEmpty() && keys.getFirst().s("cle").matches("[a-zA-Z0-9_]+")) fk=keys.getFirst().s("cle");
        String join=" JOIN entreprises e ON e.id=o.`"+fk+"` ";
        boolean schedule=EntrepriseController.agenda(c);
        Map<String,List<String>> skills=new HashMap<>();
        for(Row row:query(c,"SELECT oc.offre_id AS ref,k.nom FROM offre_competences oc JOIN competences k ON k.id=oc.competence_id UNION ALL SELECT 0,k.nom FROM etudiant_competences ec JOIN competences k ON k.id=ec.competence_id WHERE ec.etudiant_id=? ORDER BY nom",s.s("id")))
            skills.computeIfAbsent(row.s("ref"),key->new ArrayList<>()).add(row.s("nom"));
        return new Data(s,query(c,"SELECT o.*,e.raison_sociale FROM offres o"+join+
            "WHERE o.statut='VALIDEE' AND o.date_limite>=CURRENT_DATE AND o.nombre_places>(SELECT COUNT(*) FROM candidatures ca WHERE ca.offre_id=o.id AND ca.statut='ACCEPTEE') ORDER BY o.date_limite,o.id DESC"),
            query(c,"SELECT a.*,af.statut AS affectation,o.titre,o.ville,o.date_debut,o.date_fin,o.mode_travail,e.raison_sociale"+(schedule?",DATE_FORMAT(rd.debut,'%Y-%m-%dT%H:%i') AS rdv,rd.lieu":"")+" FROM candidatures a JOIN offres o ON o.id=a.offre_id"+join+" LEFT JOIN affectations af ON af.candidature_id=a.id "+(schedule?" LEFT JOIN internova_rdv rd ON rd.candidature_id=a.id ":"")+
            "WHERE a.etudiant_id=? ORDER BY a.date_candidature DESC",s.s("id")),
            query(c,"SELECT id,titre,message,lue+0 AS lu,date_creation FROM notifications WHERE utilisateur_id=? ORDER BY date_creation DESC",s.s("utilisateur_id")),
            query(c,"SELECT h.candidature_id,h.ancien_statut AS precedent,h.nouveau_statut AS statut,h.date_changement FROM historique_candidatures h JOIN candidatures a ON a.id=h.candidature_id WHERE a.etudiant_id=? ORDER BY h.id DESC",s.s("id")),skills);
    }
    @FunctionalInterface private interface Work {void run(Connection c)throws Exception;}
    private void load(Work action,Button destination){load(action,destination,()->{});}
    private void load(Work action,Button destination,Runnable done){
        var parent=mainArea.getParent();
        parent.setDisable(true);
        Thread.startVirtualThread(()->{
            boolean saved=false;
            try(var c=DatabaseConnection.getConnection()){
                if(action!=null){
                    c.setAutoCommit(false);
                    try{action.run(c);c.commit();saved=true;}
                    catch(Exception ex){c.rollback();throw ex;}
                    c.setAutoCommit(true);
                }
                Data fresh=read(c);
                Platform.runLater(()->{
                    parent.setDisable(false);
                    if(closed)return;
                    data=fresh;pendingReminder=false;
                    prefs=Preferences.userRoot().node("internova/etudiant/"+data.student.s("id"));
                    if(action==null&&current==null)sort=prefs.get("order","Date limite");
                    show(destination);checkReminders();done.run();
                });
            }catch(Exception ex){
                ex.printStackTrace();
                String msg=ex instanceof WrongPassword?"Mot de passe actuel incorrect.":saved?"Enregistrement réussi. Actualisation impossible.":action==null?
                    "Chargement impossible. Vérifiez la console Eclipse et MySQL.":"Modification impossible. Actualisez les données et réessayez.";
                Platform.runLater(()->{
                    parent.setDisable(false);
                    if(closed)return;
                    if(data==null) offresContainer.getChildren().setAll(label(msg,"empty-state"),button("Réessayer",()->load(null,btnAccueil)));
                    else info(msg);
                });
            }
        });
    }
    private List<Button> tabs(){return List.of(btnAccueil,btnOffres,btnCandidatures,btnFavoris,btnEntretiens,btnProfil,btnParametres,btnNotifications,stageTab);}
    private final javafx.beans.property.BooleanProperty hasStage=new javafx.beans.property.SimpleBooleanProperty();
    private HBox search;
    private StackPane layers;
    private final Map<String,javafx.scene.image.Image> icons=new HashMap<>();
    private javafx.scene.image.ImageView art(String key,double width){
        var view=new javafx.scene.image.ImageView(icons.computeIfAbsent(key,k->new javafx.scene.image.Image(
            getClass().getResource("/student/"+k+".png").toExternalForm())));
        view.setPreserveRatio(true);view.setFitWidth(width);view.setMouseTransparent(true);return view;
    }
    private <T extends Labeled> T icon(T b,String key){
        b.setGraphic(art(key,25));b.setGraphicTextGap(9);return b;
    }
    private Label serif(String text,int size,String color){
        var l=ink(text,size,color,false);l.setStyle(l.getStyle()+"-fx-font-family:'Liberation Serif';");return l;
    }
    private Button wide(Button b){b.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(b,Priority.ALWAYS);return b;}
    private StackPane dark(Region body,String motif){
        var pane=new StackPane();pane.getStyleClass().add("cocoa");
        if(motif!=null){
            var img=art(motif,77);
            StackPane.setAlignment(img,motif.endsWith("HG")?Pos.TOP_LEFT:Pos.TOP_RIGHT);pane.getChildren().add(img);
            if(motif.endsWith("HG")||motif.endsWith("HD")){
                var corner=art(motif.endsWith("HG")?"10-Motif_BD":"11-Motif_BG",62);
                StackPane.setAlignment(corner,motif.endsWith("HG")?Pos.BOTTOM_RIGHT:Pos.BOTTOM_LEFT);
                pane.getChildren().add(corner);
            }
        }
        body.setPadding(new javafx.geometry.Insets(18));pane.getChildren().add(body);return pane;
    }
    private StackPane hero(Region content,String file,double height,double ratio){
        var img=art(file,200);img.setPreserveRatio(false);img.setManaged(false);
        var pane=new StackPane(img);pane.getStyleClass().add("cocoa");
        pane.setMinHeight(height);pane.setPrefHeight(height);
        img.fitWidthProperty().bind(pane.widthProperty().multiply(ratio));img.fitHeightProperty().bind(pane.heightProperty());
        img.layoutXProperty().bind(pane.widthProperty().subtract(img.fitWidthProperty()));
        var shade=new Region();shade.setStyle("-fx-background-color:linear-gradient(to right,#502b18 0%,#502b18 "+(int)(100-ratio*100)+"%,transparent "+(int)(115-ratio*100)+"%);");
        pane.getChildren().addAll(shade,content);content.maxWidthProperty().bind(pane.widthProperty().multiply(1-ratio+.14));
        StackPane.setAlignment(content,Pos.CENTER_LEFT);content.setPadding(new javafx.geometry.Insets(15,0,15,23));
        var clip=new Rectangle();clip.widthProperty().bind(pane.widthProperty());clip.heightProperty().bind(pane.heightProperty());clip.setArcWidth(28);clip.setArcHeight(28);pane.setClip(clip);
        return pane;
    }
    private Region divider(){var r=new Region();r.setMinSize(1,49);r.setMaxSize(1,49);r.setStyle("-fx-background-color:#d6bda7;");return r;}
    private StackPane badge(String name){
        var initials=Arrays.stream(name.split("\\s+")).filter(t->!t.isEmpty()).limit(2).map(t->t.substring(0,1)).collect(java.util.stream.Collectors.joining()).toUpperCase(Locale.ROOT);
        if(initials.equals("AD"))return new StackPane(art("03-Rosace_AD",49));
        var l=serif(initials,15,"white");var p=new StackPane(l);p.setMinSize(35,35);p.setMaxSize(35,35);
        p.setStyle("-fx-background-color:#b67919,#7e451b;-fx-background-insets:0,3;-fx-background-radius:13,20;");return p;
    }
    private StackPane person(double radius){
        var c=new Circle(radius);c.setStroke(javafx.scene.paint.Color.web("#e5b950"));c.setStrokeWidth(3);
        var image=photo(data.student.s("photo"));var p=new StackPane(c);
        if(image==null){c.setFill(javafx.scene.paint.Color.web(WINE));p.getChildren().add(serif(lblInitiales.getText(),20,"white"));}
        else paint(c,image);return p;
    }
    @FXML private void initialize(){
        for(String face:List.of("LiberationSerif-Regular","LiberationSerif-Italic","LiberationSans-Regular"))
            javafx.scene.text.Font.loadFont(getClass().getResource("/student/"+face+".ttf").toExternalForm(),16);
        var bell=new SVGPath();bell.setContent("M2 23 Q6 20 6 14 V11 A9 9 0 0 1 24 11 V14 Q24 20 28 23 Z M11 27 Q15 32 19 27 M15 2 V0");
        bell.setFill(null);bell.setStroke(javafx.scene.paint.Color.web("#633419"));bell.setStrokeWidth(2.3);
        btnNotifications.setGraphic(bell);notificationDot.setManaged(true);
        StackPane.setMargin(notificationDot,new javafx.geometry.Insets(1,2,0,0));
        var root=(BorderPane)mainArea.getParent();
        var shell=new BorderPane();
        var railNode=root.getLeft();root.setLeft(null);root.setCenter(null);
        shell.setLeft(railNode);shell.setCenter(mainArea);
        // Lay out in logical pixels and expand uniformly on large displays.
        var frame=new Pane(){
            final javafx.scene.transform.Scale zoom=new javafx.scene.transform.Scale();
            {shell.setManaged(false);shell.getTransforms().add(zoom);getChildren().add(shell);}
            @Override protected void layoutChildren(){
                double scale=Math.clamp(getWidth()/1280.0,.84,1.50);
                zoom.setX(scale);zoom.setY(scale);
                shell.resizeRelocate(0,0,getWidth()/scale,getHeight()/scale);
                shell.layout();
            }
        };
        root.setCenter(frame);
        shell.getStylesheets().add(getClass().getResource("/css/etudiant.css").toExternalForm());
        var tools=(HBox)mainArea.getTop();search=(HBox)tools.getChildren().getFirst();
        var logo=new Label("Internova",art("01-Toque",52));logo.getStyleClass().add("signature");
        var nav=line(logo,new Separator(javafx.geometry.Orientation.VERTICAL),gap());
        nav.getStyleClass().add("student-nav");
        stageTab.managedProperty().bind(stageTab.visibleProperty());stageTab.setVisible(false);
        for(var b:List.of(btnAccueil,btnOffres,btnCandidatures,btnFavoris,btnEntretiens,stageTab)){
            b.setGraphic(null);b.setContentDisplay(ContentDisplay.TEXT_ONLY);b.getStyleClass().setAll("button","section-link");
            b.setMinWidth(Region.USE_PREF_SIZE);b.setPrefWidth(Region.USE_COMPUTED_SIZE);b.setMaxWidth(Region.USE_PREF_SIZE);
            nav.getChildren().add(b);
        }
        nav.getChildren().add(gap());nav.getChildren().addAll(List.copyOf(tools.getChildren().subList(2,tools.getChildren().size())));
        for(Node n:nav.getChildren())if(n instanceof Separator sep)sep.setMaxHeight(26);
        shell.setLeft(null);shell.setTop(nav);mainArea.setTop(null);
        var compact=new MenuButton("Menu");
        for(var link:List.of(btnAccueil,btnOffres,btnCandidatures,btnFavoris,btnEntretiens,stageTab)){
            var item=new MenuItem(link.getText());item.setOnAction(e->link.fire());
            if(link==stageTab)item.visibleProperty().bind(hasStage);
            compact.getItems().add(item);
        }
        nav.getChildren().add(2,compact);compact.setVisible(false);compact.managedProperty().bind(compact.visibleProperty());
        shell.widthProperty().addListener((obs,a,b)->{
            boolean narrow=b.doubleValue()<1240;
            boolean tiny=b.doubleValue()<838;compact.setVisible(tiny);
            for(var button:List.of(btnAccueil,btnOffres,btnCandidatures,btnFavoris,btnEntretiens)){
                button.setVisible(!tiny);button.setManaged(!tiny);
            }
            stageTab.setVisible(!tiny&&hasStage.get());
            for(var button:List.of(btnAccueil,btnOffres,btnCandidatures,btnFavoris,btnEntretiens,stageTab))
                button.setStyle(narrow?"-fx-font-size:13;-fx-padding:8 5;":"");
            nav.setSpacing(narrow?3:5);logo.setText(b.doubleValue()<910?"":"Internova");
            lblNomProfil.setManaged(!narrow);lblNomProfil.setVisible(!narrow);
        });
        mainArea.setCenter(new StackPane(offresContainer));
    }
    private void home(){
        var v=atlasPage(lblBienvenue.getText());
        var copy=new VBox(12,serif(data.offers.size()+" offres\ndisponibles",29,"#fff8eb"),rule(),action("Explorer les offres  →",false,btnOffres::fire));copy.setAlignment(Pos.CENTER_LEFT);
        var counts=new VBox(9);
        int i=0;
        for(Button b:List.of(btnCandidatures,btnFavoris,btnEntretiens)){
            var value=serif("",22,WINE);value.textProperty().bind(List.of(lblNbCandidatures,lblNbFavoris,lblNbEntretiens).get(i).textProperty());
            var row=line(icon(ink(b.getText(),14,WINE,false),List.of("01-Dossier","01-Favoris","01-Entretiens").get(i++)),gap(),value,serif("›",21,WINE));
            row.getStyleClass().add("shortcut");row.setOnMouseClicked(e->b.fire());row.setFocusTraversable(true);row.setOnKeyPressed(e->{if(e.getCode()==javafx.scene.input.KeyCode.ENTER)b.fire();});VBox.setVgrow(row,Priority.ALWAYS);counts.getChildren().add(row);
        }
        var see=action("Tout voir  →",false,btnVoirToutes::fire);see.setStyle("-fx-background-color:transparent;-fx-font-size:16;-fx-text-fill:#532c18;");
        var left=new VBox(16,AtelierEtudiant.columns(List.of(hero(copy,"Bureau_detail",219,.63),counts),68,620),
            line(serif("Offres pour vous",25,WINE),gap(),see),offresContainer);
        var avatar=person(37);var pct=tag(lblProgression.getText(),WINE,"#ffd67b");avatar.getChildren().add(pct);StackPane.setAlignment(pct,Pos.BOTTOM_RIGHT);
        var manage=new Hyperlink(btnCV.getText());manage.setStyle("-fx-text-fill:#ffd473;");manage.setOnAction(e->btnCV.fire());
        var identity=dark(line(avatar,new VBox(4,serif("Mon profil",19,"white"),ink(lblProgression.getText().startsWith("100")?"Profil complet":"Profil à compléter",13,"white",false),manage)),"01-Motif_profil");
        avatar.setOnMouseClicked(e->btnProfil.fire());
        var cal=surface(line(lblMois,gap(),btnMoisPrecedent,btnMoisSuivant),calendarGrid);
        identity.setMinHeight(128);interviewCard.setMinHeight(100);var right=new VBox(15,identity,cal,interviewCard,line(icon(action("Paramètres",false,btnParametres::fire),"01-Roue"),gap(),icon(action("Déconnexion",false,btnDeconnexion::fire),"01-Sortie")));
        v.getChildren().add(AtelierEtudiant.columns(List.of(left,right),67,945));calendar();offers(offresContainer,2);
    }
    private Region rule(){var r=new Region();r.setMinSize(72,3);r.setMaxSize(72,3);r.setStyle("-fx-background-color:#d89511;");return r;}
    private boolean drawerOpen;
    private void closeLayer(){drawerOpen=false;if(layers!=null)layers.getChildren().getFirst().setMouseTransparent(false);if(layers!=null&&layers.getChildren().size()>1)layers.getChildren().remove(1,layers.getChildren().size());}
    private void overlay(Region panel,boolean side){
        closeLayer();drawerOpen=side;
        var dim=new Region();dim.setStyle("-fx-background-color:rgba(39,23,16,.34);");
        dim.setOnMouseClicked(e->closeLayer());
        if(!side)panel.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane.setAlignment(panel,side?Pos.CENTER_RIGHT:Pos.CENTER);
        Region front=panel;
        if(!side&&mainArea.getHeight()<475){
            var wrapper=new ScrollPane(panel);wrapper.setFitToWidth(true);wrapper.setMaxWidth(panel.getMaxWidth()+15);
            wrapper.setStyle("-fx-background-color:transparent;-fx-background:transparent;");
            wrapper.setMaxHeight(Region.USE_PREF_SIZE);wrapper.setPrefViewportHeight(side?550:panel.getMaxWidth()>455?425:365);
            front=wrapper;
        }
        var cover=new StackPane(dim,front);
        layers.getChildren().getFirst().setMouseTransparent(true);
        cover.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED,e->{if(e.getCode()==javafx.scene.input.KeyCode.ESCAPE)closeLayer();});
        layers.getChildren().add(cover);cover.setFocusTraversable(true);cover.requestFocus();
    }
    public void ouvrirSession(String adresse,Runnable logout){
        bindSession(adresse,logout);
        load(null,btnAccueil);
    }
    private void bindSession(String adresse,Runnable logout){
        mail=adresse;
        var css=".scroll-bar:vertical{-fx-pref-width:9px;-fx-background-color:transparent;} .scroll-bar:vertical .thumb{-fx-background-color:#cfb7a8;-fx-background-radius:8;} .scroll-bar:vertical .track{-fx-background-color:#fcf6ee;}";
        mainArea.getParent().getStylesheets().add("data:text/css;base64,"+Base64.getEncoder().encodeToString(css.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        btnDeconnexion.setOnAction(e->{closed=true;logout.run();});
        for(Button b:tabs()) b.setOnAction(e->{if(b==btnNotifications||b==stageTab||b==btnCandidatures)load(null,b);else if(data!=null)show(b);else load(null,b);});
        btnExplorer.setOnAction(e->btnOffres.fire());
        btnVoirToutes.setOnAction(e->btnOffres.fire());
        var menu=new ContextMenu();
        for(Button entry:List.of(btnProfil,btnParametres,stageTab,btnDeconnexion)){
            var item=new MenuItem(entry.getText());if(entry==stageTab)item.visibleProperty().bind(hasStage);item.setOnAction(e->entry.fire());menu.getItems().add(item);
        }
        btnMenuProfil.setOnAction(e->menu.show(btnMenuProfil,javafx.geometry.Side.BOTTOM,0,0));
        lblNomProfil.setOnMouseClicked(e->btnProfil.fire());
        var timer=new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.minutes(1),e->{
            if(data!=null&&!closed&&!mainArea.isDisabled())checkReminders();
        }));
        timer.setCycleCount(javafx.animation.Animation.INDEFINITE);timer.play();
        btnDeconnexion.addEventFilter(javafx.event.ActionEvent.ACTION,e->timer.stop());
        btnCV.setOnAction(e->{if(data!=null){if(current==btnProfil)((ScrollPane)layers.getChildren().getFirst()).setVvalue(0);else show(btnProfil);}});
        searchField.setOnAction(e->btnOffres.fire());
        searchField.textProperty().addListener((o,a,b)->{if(data!=null&&browsing){pageIndex=0;show(btnOffres);}});
        btnMoisPrecedent.setOnAction(e->{month=month.minusMonths(1);calendar();});
        btnMoisSuivant.setOnAction(e->{month=month.plusMonths(1);calendar();});
        interviewCard.setOnMouseClicked(e->btnEntretiens.fire());
        offresContainer.getChildren().setAll(label("Chargement des offres…","empty-state"));
    }
    private Label label(String text,String style){
        Label l=new Label(text);l.setWrapText(true);l.getStyleClass().add(style);return l;
    }
    private Button button(String text,Runnable click){
        Button b=new Button(text);b.getStyleClass().add("apply-button");b.setOnAction(e->click.run());return b;
    }
    private VBox box(String style,Node... nodes){
        VBox v=new VBox(10,nodes);v.getStyleClass().add(style);return v;
    }
    private void info(String msg){new Alert(Alert.AlertType.INFORMATION,msg,ButtonType.OK).showAndWait();}
    private static final String ATLAS_CSS="""
        .viewport { -fx-background-color:#fcf6ee; }
        .date-picker,.date-picker .text-field,.date-picker .arrow-button { -fx-background-color:#fbf0e4;-fx-background-radius:8;-fx-padding:5; }
        .date-picker .arrow-button .arrow { -fx-background-color:#653c24; }
        .check-box { -fx-text-fill:#492e1c; -fx-font-size:13px; -fx-cursor:hand; }
        .check-box .box { -fx-background-color:#fffdfa;-fx-border-color:#c59b79;-fx-border-radius:4;-fx-background-radius:4;-fx-padding:4; }
        .check-box:selected .box { -fx-background-color:#653c24;-fx-border-color:#653c24; }
        .check-box:selected .mark { -fx-background-color:white; }
        .text-area .content { -fx-background-color:white; -fx-background-radius:8; }
        .button:focused,.text-area:focused,.check-box:focused,.combo-box:focused { -fx-effect:dropshadow(gaussian,#c68d47,4,0.65,0,0); }
        """;
    private boolean browsing;
    private VBox page(String title){
        browsing=false;
        var body=box("content",label(title,"section-title"));body.setMinWidth(865);
        var scroll=new ScrollPane(body);scroll.setFitToWidth(true);
        scroll.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED,e->{
            if(scroll.isMouseTransparent()){e.consume();if(e.getCode()==javafx.scene.input.KeyCode.ESCAPE)closeLayer();}
        });

        scroll.setStyle("-fx-background:#fcf6ee;-fx-background-color:#fcf6ee;-fx-padding:0;");
        scroll.getStylesheets().add("data:text/css;base64,"+Base64.getEncoder().encodeToString(ATLAS_CSS.getBytes(java.nio.charset.StandardCharsets.UTF_8)));scroll.getStyleClass().add("dashboard-scroll");
        drawerOpen=false;layers=new StackPane(scroll);mainArea.setCenter(layers);return body;
    }
    private boolean fav(Row o){return prefs.getBoolean("fav"+o.s("id"),false);}
    private boolean interview(Row a){return a.s("statut").equals("ENTRETIEN");}
    
    private void show(Button b){
        if(layers==null&&b==btnNotifications){show(btnAccueil);}
        hasStage.set(data.applications.stream().anyMatch(a->a.s("statut").equals("ACCEPTEE")));
        stageTab.setVisible(hasStage.get()&&mainArea.getParent().getLayoutBounds().getWidth()>=838);
        if(b==btnNotifications&&layers!=null){
            notificationDot.setVisible(prefs.getBoolean("dot",true)&&(pendingReminder||data.notes.stream().anyMatch(n->n.s("lu").equals("0"))));
            notifications();return;
        }
        current=b;browsing=false;
        for(var t:tabs()){t.getStyleClass().remove("active");if(t==b)t.getStyleClass().add("active");}
        Row s=data.student;
        String name=s.s("prenom").strip();
        if(name.isEmpty())name="Étudiant";
        name=name.substring(0,1).toUpperCase(Locale.FRENCH)+name.substring(1);
        lblNomProfil.setText(name);lblInitiales.setText(name.substring(0,1));
        lblBienvenue.setText((LocalTime.now().getHour()<18?"Bonjour, ":"Bonsoir, ")+name+" !");
        avatar(s);
        btnCV.setText(s.s("cv").isBlank()?"Ajouter mon CV →":"Gérer mon CV →");
        int pct=(int)(100*List.of("nom","prenom","ecole","filiere","niveau","ville","telephone","cv").stream().filter(k->!s.s(k).isBlank()).count()/8);
        lblProgression.setText(pct+" %");profileArc.setLength(-3.6*pct);
        lblNbOffres.setText(""+data.offers.size());
        lblNbFavoris.setText(""+data.offers.stream().filter(this::fav).count());
        lblNbCandidatures.setText(""+data.applications.size());
        var interviews=data.applications.stream().filter(this::interview).toList();
        lblNbEntretiens.setText(""+interviews.size());
        notificationDot.setVisible(prefs.getBoolean("dot",true)&&(pendingReminder||data.notes.stream().anyMatch(n->n.s("lu").equals("0"))));
        lblEntrepriseEntretien.setText("Aucun entretien à venir");
        lblDetailsEntretien.setText(interviews.isEmpty()?"":"Voir mes entretiens");
        interviews.stream().filter(a->appointment(a).compareTo(LocalDateTime.now().withSecond(0).withNano(0).toString())>=0)
            .min(Comparator.comparing(a->appointment(a))).ifPresent(a->{
                lblEntrepriseEntretien.setText(a.s("raison_sociale"));lblDetailsEntretien.setText(stamp(appointment(a)));
            });
        if(b==btnAccueil){
            home();
        }else if(b==btnOffres||b==btnFavoris){
            catalog(b);
        }else if(b==btnCandidatures||b==btnEntretiens){if(b==btnEntretiens)meetings();else applications();}
        else if(b==stageTab)stagePage();
        else if(b==btnProfil)profile(false);
        else if(b==btnNotifications)notifications();
        else settings();
    }
    private final Map<String,String> filters=new HashMap<>();
    private static final String WINE="#653c24";
    private Label ink(String text,int size,String color,boolean bold){
        Label l=new Label(text);l.setWrapText(true);l.setMinWidth(0);
        l.setStyle("-fx-font-size:"+(size<16?size+2:size+3)+"px;-fx-text-fill:"+color+";"+(bold?"-fx-font-weight:bold;":"-fx-font-weight:normal;"));
        return l;
    }
    private HBox line(Node... nodes){
        HBox h=new HBox(9,nodes);h.setAlignment(javafx.geometry.Pos.CENTER_LEFT);return h;
    }
    private Region gap(){
        Region g=new Region();HBox.setHgrow(g,Priority.ALWAYS);return g;
    }
    private Button action(String caption,boolean solid,Runnable callback){
        var b=new Button(caption);
        b.setStyle("-fx-cursor:hand;-fx-font-size:16px;-fx-font-weight:normal;-fx-padding:7 11;-fx-border-radius:15;-fx-border-color:#be9d80;-fx-background-radius:15;-fx-background-color:"+(solid?WINE:"#fff9f2")+";-fx-text-fill:"+(solid?"white":WINE)+";");
        b.setOnAction(e->callback.run());b.setMinWidth(Region.USE_PREF_SIZE);
        b.setOnMouseEntered(e->b.setOpacity(.82));b.setOnMouseExited(e->b.setOpacity(1));return b;
    }
    private String date(String value){
        if(value.isBlank())return "à préciser";
        return LocalDate.parse(value).format(DateTimeFormatter.ofPattern("d MMMM yyyy",Locale.FRENCH));
    }
    private String duration(Row o){
        if(o.s("date_debut").isEmpty()||o.s("date_fin").isEmpty())return "Durée à préciser";
        var a=LocalDate.parse(o.s("date_debut"));var b=LocalDate.parse(o.s("date_fin"));
        long days=java.time.temporal.ChronoUnit.DAYS.between(a,b)+1;if(days>0&&days%30==0)return days/30+" mois";
        var p=Period.between(a,b.plusDays(1));
        if(p.toTotalMonths()>0&&p.getDays()<2)return p.toTotalMonths()+" mois";
        return (java.time.temporal.ChronoUnit.DAYS.between(a,b)+1)+" jours";
    }
    private String pay(Row o){
        if(o.s("remuneration").isBlank())return "Non précisée";
        var amount=new java.math.BigDecimal(o.s("remuneration"));
        return amount.signum()==0?"Non rémunéré":java.text.NumberFormat.getNumberInstance(Locale.FRANCE).format(amount)+" DH";
    }
    private Label tag(String text,String fg,String bg){
        var t=ink(text,12,fg,false);t.setStyle(t.getStyle()+"-fx-background-color:"+bg+";-fx-background-radius:20;-fx-padding:4 9;");return t;
    }
    private Region shortDivider(){
        var d=divider();d.setMinHeight(17);d.setMaxHeight(17);return d;
    }
    private HBox fact(String path,String text){
        var svg=new SVGPath();svg.setContent(path);svg.setFill(null);svg.setStroke(javafx.scene.paint.Color.web("#995634"));svg.setStrokeWidth(1.35);
        var h=line(svg,ink(text,12,"#54413a",false));h.setSpacing(5);return h;
    }
    private String mode(String m){
        return switch(m){case "DISTANCIEL"->"À distance";case "HYBRIDE"->"Hybride";case "PRESENTIEL"->"Présentiel";default->"À préciser";};
    }
    private String folded(String text){
        return java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).strip();
    }
    private String sort="Date limite";
    private StackPane banner(String caption){
        var title=serif(caption,44,"#492717");title.setStyle(title.getStyle()+"-fx-font-style:italic;");
        var row=line(new VBox(5,title,rule()),gap());search.setMaxHeight(45);search.setPrefWidth(565);row.setPadding(new javafx.geometry.Insets(0,10,0,18));
        if(!caption.equals("Mon stage"))row.getChildren().add(search);
        return new StackPane(row);
    }
    private String shortDate(String iso){return iso.isBlank()?"À préciser":LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM yyyy",Locale.FRENCH));}
    private void refresh(){
        load(null,current,()->{
            var toast=tag("✓  Données actualisées","#435524","#e6edd4");var pane=layers;
            StackPane.setAlignment(toast,Pos.TOP_CENTER);pane.getChildren().add(toast);
            var pause=new javafx.animation.PauseTransition(javafx.util.Duration.seconds(2));
            pause.setOnFinished(e->pane.getChildren().remove(toast));pause.play();
        });
    }
    private Set<String> skillSet(String key){
        var result=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for(String skill:data.skills.getOrDefault(key,List.of()))if(skill!=null&&!skill.isBlank())result.add(skill.strip());
        return result;
    }
    private double score(Row o){
        var needs=skillSet(o.s("id"));var mine=skillSet("0");
        return needs.isEmpty()?-1:(double)needs.stream().filter(mine::contains).count()/needs.size();
    }
    private int pageIndex;
    private void catalog(Button b){
        var v=page("");
        v.setStyle("-fx-padding:22;-fx-spacing:13;-fx-background-color:#fcf6ee;");
        v.getChildren().setAll(banner(b==btnOffres?"Offres de stage":"Mes favoris"));
        if(b==btnOffres){
            var tools=surface(icon(heading("Filtres"),"02-Filtres"));tools.setSpacing(14);
            String[] keys={"ville","secteur","type_stage","mode_travail"};
            String[] names={"Toutes les villes","Tous les domaines","Type de stage","Mode de travail"};
            for(int i=0;i<keys.length;i++){
                String key=keys[i],all=names[i];
                tools.getChildren().add(serif(List.of("Ville","Domaine","Type de stage","Mode de travail").get(i),17,WINE));
                if(key.equals("mode_travail")&&prefs.getBoolean("remote",false)){
                    tools.getChildren().add(tag("À distance (Paramètres)",WINE,"#f4e5db"));continue;
                }
                var select=new ComboBox<String>();select.getItems().add(all);
                data.offers.stream().map(o->o.s(key)).filter(t->!t.isBlank()).distinct().sorted().map(t->key.equals("mode_travail")?mode(t):t).forEach(select.getItems()::add);
                select.setMaxWidth(Double.MAX_VALUE);select.setValue(filters.getOrDefault(key,all));
                select.setStyle("-fx-background-color:#fffdfa;-fx-border-color:#e5d2c2;-fx-border-radius:8;-fx-background-radius:8;-fx-padding:3;-fx-cursor:hand;");
                select.setOnAction(e->{if(all.equals(select.getValue()))filters.remove(key);else filters.put(key,select.getValue());pageIndex=0;show(b);});
                if(i<2)tools.getChildren().add(select);
                else{
                    var values=new LinkedHashSet<String>(key.equals("mode_travail")?List.of("Présentiel","Hybride","À distance"):List.of("PFA","PFE"));
                    values.addAll(select.getItems());values.remove(all);
                    for(String option:values){
                        var check=new CheckBox(option);var chosen=new LinkedHashSet<>(Arrays.asList(filters.getOrDefault(key,"").split(";")));chosen.remove("");
                        check.setSelected(chosen.contains(option));
                        check.setOnAction(e->{if(check.isSelected())chosen.add(option);else chosen.remove(option);
                            if(chosen.isEmpty())filters.remove(key);else filters.put(key,String.join(";",chosen));pageIndex=0;show(b);});
                        tools.getChildren().add(check);
                    }
                }
            }
            tools.getChildren().add(action("Réinitialiser",false,()->{pageIndex=0;filters.clear();searchField.clear();show(b);}));
            var results=new VBox(14);results.setMinWidth(0);
            v.getChildren().add(AtelierEtudiant.columns(List.of(tools,results),21,930));
            browsing=true;offers(results,Integer.MAX_VALUE);return;
        }
        if(b==btnFavoris){favoritesBar(v);if(data.offers.stream().noneMatch(this::fav))return;}
        browsing=b==btnOffres;offers(v,Integer.MAX_VALUE);
    }
    private boolean matches(Row o){
        if(current==btnFavoris)return fav(o)&&(favoriteGroup==0||sentFor(o)==(favoriteGroup==2));
        if(current!=btnOffres)return true;
        boolean remote=prefs.getBoolean("remote",false);
        if(remote&&!o.s("mode_travail").equals("DISTANCIEL"))return false;
        for(var f:filters.entrySet()){
            boolean m=f.getKey().equals("mode_travail");
            if(m&&remote)continue;
            if(!Arrays.asList(f.getValue().split(";")).contains(m?mode(o.s(f.getKey())):o.s(f.getKey())))return false;
        }
        String hay=folded(o.s("titre")+" "+o.s("raison_sociale")+" "+o.s("ville")+" "+o.s("secteur"));
        for(String token:folded(searchField.getText()).split("\\s+"))if(!hay.contains(token))return false;
        return true;
    }
    private void offers(VBox v,int max){
        boolean home=v==offresContainer;
        if(home){v.getChildren().clear();v.setStyle("-fx-spacing:8;");}
        var stream=data.offers.stream().filter(this::matches);
        if(home)stream=stream.sorted(Comparator.comparingDouble(this::score).reversed());
        if(!home&&sort.equals("Indemnité décroissante"))
            stream=stream.sorted(Comparator.comparing((Row r)->new java.math.BigDecimal(r.s("remuneration").isBlank()?"-1":r.s("remuneration"))).reversed());
        if(!home&&sort.equals("Date de début"))stream=stream.sorted(Comparator.comparing(r->r.s("date_debut")));
        var list=stream.limit(max).toList();
        if(!home){
            var order=new ComboBox<String>();order.getItems().addAll("Date limite","Indemnité décroissante","Date de début");
            order.setValue(sort);order.setStyle("-fx-background-color:transparent;-fx-cursor:hand;-fx-font-size:12;");
            order.setOnAction(e->{sort=order.getValue();show(current);});
            var refresh=action("↻  Actualiser",false,this::refresh);
            if(current==btnFavoris&&v.getChildren().getLast() instanceof FlowPane tabs){var bar=line();bar.getChildren().addAll(List.copyOf(tabs.getChildren()));bar.getChildren().addAll(gap(),muted("Trier par"),order,refresh);v.getChildren().set(v.getChildren().size()-1,bar);}
            else v.getChildren().add(line(ink(list.size()+(list.size()>1?" offres":" offre"),14,WINE,true),gap(),ink("Trier par",12,"#785647",false),order,refresh));
        }
        if(current==btnFavoris){
            if(!list.isEmpty()){
                var header=table(new Region(),muted("Entreprise"),muted("Intitulé de l’offre"),muted("Lieu"),muted("Durée"),muted("Type"),muted("Modalité"),muted("Indemnité"),muted("Date limite"),muted("Actions"));
                header.setStyle(header.getStyle()+"-fx-background-color:#f8ecde;");var grid=surface(header);grid.setMinWidth(0);grid.setSpacing(0);
                for(Row o:list)grid.getChildren().add(favoriteRow(o));v.getChildren().add(grid);
            }
        }else{
            int pages=(list.size()+3)/4;
            pageIndex=Math.max(0,Math.min(pageIndex,pages-1));
            var slice=home?list:list.subList(pageIndex*4,Math.min(list.size(),pageIndex*4+4));
            if(slice.size()==1)v.getChildren().add(tile(slice.getFirst(),home));
            else if(!slice.isEmpty())v.getChildren().add(AtelierEtudiant.columns(slice.stream().map(o->tile(o,home)).toList(),50,home?650:790));
            if(!home&&pages>1){
                var pager=new FlowPane(6,6);pager.setAlignment(Pos.CENTER);if(pageIndex>0)pager.getChildren().add(action("‹",false,()->{pageIndex--;show(btnOffres);}));
                for(int i=0;i<pages;i++){int index=i;pager.getChildren().add(action(""+(i+1),i==pageIndex,()->{pageIndex=index;show(btnOffres);}));}
                if(pageIndex+1<pages)pager.getChildren().add(action("›",false,()->{pageIndex++;show(btnOffres);}));v.getChildren().add(pager);
            }
        }
        if(list.isEmpty())v.getChildren().add(label(current==btnFavoris?"Aucune offre dans cette catégorie.":data.offers.isEmpty()?"Aucune offre ouverte pour le moment.":"Aucun résultat. Essayez de réinitialiser les filtres.","empty-state"));
    }
    private VBox tile(Row o,boolean home){
        String company=o.s("raison_sociale");
        String letters=Arrays.stream(company.strip().split("\\s+")).filter(t->!t.isEmpty()).limit(2).map(t->t.substring(0,1)).collect(java.util.stream.Collectors.joining()).toUpperCase(Locale.ROOT);
        var logo=ink(letters,16,WINE,true);
        logo.setStyle(logo.getStyle()+"-fx-background-color:#f6e7d3;-fx-background-radius:12;-fx-alignment:center;");
        logo.setMinSize(43,43);logo.setPrefSize(43,43);
        var title=ink(o.s("titre"),home?21:18,"#492e1c",false);
        title.setStyle(title.getStyle()+"-fx-font-family:'Liberation Serif';-fx-cursor:hand;");
        title.setOnMouseClicked(e->detail(o));
        var identity=new VBox(3,title,ink(company,12,"#806354",false));identity.setMinWidth(0);HBox.setHgrow(identity,Priority.ALWAYS);
        var heart=new ToggleButton();heart.setSelected(fav(o));
        var shape=new SVGPath();shape.setContent("M10 18 L2 10 C-3 4 5 -2 10 4 C15 -2 23 4 18 10 Z");
        shape.setStroke(javafx.scene.paint.Color.web(WINE));shape.setStrokeWidth(1.6);
        heart.setGraphic(shape);heart.setStyle("-fx-background-color:transparent;-fx-padding:6;-fx-cursor:hand;");heart.setMinWidth(34);
        Runnable sync=()->{
            shape.setFill(heart.isSelected()?javafx.scene.paint.Color.web(WINE):javafx.scene.paint.Color.TRANSPARENT);
            String hint=heart.isSelected()?"Retirer des favoris":"Ajouter aux favoris";
            heart.setAccessibleText(hint);heart.setTooltip(new Tooltip(hint));
        };
        sync.run();
        heart.setOnAction(e->{
            if(!heart.isSelected())prefs.remove("due"+o.s("id"));prefs.putBoolean("fav"+o.s("id"),heart.isSelected());sync.run();
            lblNbFavoris.setText(""+data.offers.stream().filter(this::fav).count());
            if(current==btnFavoris)show(current);
        });
        var facts=new FlowPane(9,6);facts.setAlignment(javafx.geometry.Pos.CENTER_LEFT);facts.setPrefWrapLength(270);
        facts.getChildren().addAll(fact("M7 15 Q-3 5 4 2 Q7 0 10 2 Q17 5 7 15 Z M5 6 A2 2 0 1 0 9 6 A2 2 0 1 0 5 6",o.s("ville")),
            fact("M1 3 H14 V14 H1 Z M1 6 H14 M4 1 V5 M11 1 V5",duration(o)),
            fact("M1 3 H15 V13 H1 Z M1 6 H15 M10 10 H13",pay(o)));
        if(!o.s("type_stage").isBlank())facts.getChildren().add(tag(o.s("type_stage"),"#84521d","#fbedd5"));
        facts.getChildren().add(tag(mode(o.s("mode_travail")),"#505e33","#e6ebd9"));
        boolean sent=data.applications.stream().anyMatch(a->a.s("offre_id").equals(o.s("id")));
        var header=line(badge(company),ink(company,14,WINE,false),gap(),heart);
        if(home&&sent)header.getChildren().add(2,tag(status(data.applications.stream().filter(a->a.s("offre_id").equals(o.s("id"))).findFirst().orElseThrow()),"white","#827936"));
        
        var tags=line();
        while(facts.getChildren().size()>3)tags.getChildren().add(facts.getChildren().remove(3));
        facts.getChildren().add(2,shortDivider());facts.getChildren().add(1,shortDivider());facts.setHgap(5);
        
        var card=surface(header,title,facts,tags,icon(muted((home?"Clôture le ":"Date limite · ")+shortDate(o.s("date_limite"))),"01-Echeance"));
        card.setSpacing(home?13:3);card.setMinWidth(0);card.setStyle(card.getStyle()+(home?"-fx-padding:15;":"-fx-padding:6 12;"));
        if(home){card.setMinHeight(323);title.setMinHeight(56);}card.getChildren().add(compatibility(o));
        var foot=line();
        if(!home&&!sent)foot.getChildren().add(wide(action("Voir les détails",false,()->detail(o))));
        foot.getChildren().add(wide(action(sent?"Voir le suivi  →":home?"Voir l’offre  →":"Postuler",true,()->{if(sent)follow(o);else detail(o,!home);})));
        var fill=new Region();VBox.setVgrow(fill,Priority.ALWAYS);card.getChildren().addAll(fill,foot);return card;
    }
    private void detail(Row o){detail(o,false);}
    private void detail(Row o,boolean apply){
        var v=page("");v.setSpacing(10);v.setStyle("-fx-padding:20;-fx-background-color:#fcf6ee;");
        v.getChildren().setAll(banner(apply?"Ma candidature":"Détails du stage"));
        String style="-fx-padding:18;-fx-background-color:#fffbf6;-fx-background-radius:15;-fx-border-radius:15;-fx-border-color:#eedcca;";
        var card=new VBox(12);card.setStyle(style);
        String company=o.s("raison_sociale");
        String letters=Arrays.stream(company.strip().split("\\s+")).filter(t->!t.isEmpty()).limit(2).map(t->t.substring(0,1)).collect(java.util.stream.Collectors.joining()).toUpperCase(Locale.ROOT);
        var logo=ink(letters,16,WINE,true);
        logo.setStyle(logo.getStyle()+"-fx-background-color:#f6e7d3;-fx-background-radius:12;-fx-alignment:center;");
        logo.setMinSize(43,43);logo.setPrefSize(43,43);
        var title=ink(o.s("titre"),20,"#492e1c",true);
        title.setStyle(title.getStyle()+"-fx-font-family:'Liberation Serif';");
        
        var identity=new VBox(3,title,ink(company,12,"#806354",false));identity.setMinWidth(0);HBox.setHgrow(identity,Priority.ALWAYS);

        var facts=new FlowPane(14,6);facts.setPrefWrapLength(310);
        facts.getChildren().addAll(fact("M7 15 Q-3 5 4 2 Q7 0 10 2 Q17 5 7 15 Z M5 6 A2 2 0 1 0 9 6 A2 2 0 1 0 5 6",o.s("ville")),
            fact("M1 3 H14 V14 H1 Z M1 6 H14 M4 1 V5 M11 1 V5",duration(o)),
            ink(o.s("nombre_places")+("1".equals(o.s("nombre_places"))?" place":" places"),12,"#54413a",false));
        var type=tag(o.s("type_stage").isBlank()?"Stage":o.s("type_stage"),"#84521d","#fbedd5");
        var work=tag(mode(o.s("mode_travail")),"#505e33","#e6ebd9");
        type.setGraphic(fact("M1 4 H14 V13 H1 Z M5 4 V1 H10 V4 M1 8 H14",""));
        work.setGraphic(fact("M1 1 H14 V10 H1 Z M7 10 V13 M4 13 H10",""));
        facts.getChildren().add(2,shortDivider());facts.getChildren().add(1,shortDivider());facts.getChildren().addAll(type,work);
        card.getChildren().addAll(line(logo,identity,ink(pay(o),18,WINE,true)),facts,
            line(ink("Du "+date(o.s("date_debut"))+" au "+date(o.s("date_fin")),12,"#65493c",false),gap(),ink("Date limite · "+date(o.s("date_limite")),12,WINE,true)),
            new Separator(),compatibility(o),ink("Description du stage",15,WINE,true),ink(o.s("description"),14,"#492e1c",false));
        v.getChildren().addAll(line(action("← Retour",false,()->show(current)),gap(),ink(o.s("secteur"),12,"#805848",false)),card);
        if(data.applications.stream().anyMatch(a->a.s("offre_id").equals(o.s("id")))){
            card.getChildren().add(action("Voir mes candidatures",true,()->follow(o)));return;
        }
        var letter=new TextArea();letter.setWrapText(true);letter.setPrefRowCount(4);
        letter.setPromptText("Pourquoi ce stage vous intéresse-t-il ?");
        letter.setStyle("-fx-font-size:14px;-fx-background-color:#dfc4ae,white;-fx-background-insets:0,1;-fx-background-radius:10,9;-fx-padding:6;-fx-control-inner-background:white;");
        var count=ink("0 caractère",12,"#806354",false);
        letter.textProperty().addListener((obs,old,t)->{int n=t.codePointCount(0,t.length());count.setText(n+" caractère"+(n>1?"s":""));});
        var path=new javafx.beans.property.SimpleStringProperty(data.student.s("cv"));
        var name=ink("",13,"#492e1c",true);
        var open=action("Consulter",false,()->{
            var file=new java.io.File(path.get());
            if(!pdf(file)){info("PDF introuvable. Remplacez votre CV.");return;}
            try{java.awt.Desktop.getDesktop().open(file);}catch(Exception ex){info("Impossible d’ouvrir ce PDF.");}
        });
        var change=action("Remplacer",false,()->{
            var chooser=new FileChooser();chooser.setTitle("CV pour cette candidature");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF","*.pdf","*.PDF"));
            var f=chooser.showOpenDialog(mainArea.getScene().getWindow());
            if(f!=null){if(pdf(f))path.set(f.getAbsolutePath());else info("Choisissez un PDF lisible.");}
        });
        Runnable refresh=()->{boolean empty=path.get().isBlank();name.setText(empty?"Aucun CV sélectionné":new java.io.File(path.get()).getName());open.setDisable(empty);change.setText(empty?"Ajouter":"Remplacer");};
        path.addListener((obs,a,b)->refresh.run());refresh.run();
        var cvLine=line(tag("PDF",WINE,"#f6e1dc"),name,gap(),open,change);
        cvLine.setStyle("-fx-padding:10;-fx-background-color:#fbf4ec;-fx-background-radius:10;");
        var form=new VBox(12,line(ink("Lettre de motivation",15,WINE,true),ink("Facultative",12,"#806354",false),gap(),count),letter,
            ink("CV pour cette candidature",14,WINE,true),cvLine);
        form.setStyle(style);v.getChildren().add(form);
        var send=action("Envoyer ma candidature  →",true,()->{
            String cv=path.get(),text=letter.getText().strip(),sid=data.student.s("id"),oid=o.s("id");
            if(!cv.isBlank()&&!pdf(new java.io.File(cv))){info("CV introuvable. Remplacez le fichier avant de continuer.");return;}
            var dialog=new Dialog<ButtonType>();dialog.initOwner(mainArea.getScene().getWindow());dialog.setTitle("Internova · Candidature");
            var pane=dialog.getDialogPane();pane.setStyle("-fx-background-color:#fff9f1;-fx-padding:16;");
            pane.setPrefWidth(420);
            pane.setContent(new VBox(12,ink("Confirmer votre candidature ?",21,WINE,true),ink(o.s("titre")+" · "+company,15,"#492e1c",true),
                ink(name.getText()+"  ·  "+(text.isEmpty()?"Sans lettre":"Avec lettre"),13,"#65493c",false),ink("Seul le chemin local du CV est enregistré. Le PDF ne sera pas transféré.",12,"#65493c",false)));
            var ok=new ButtonType("Confirmer",ButtonBar.ButtonData.OK_DONE);
            pane.getButtonTypes().addAll(new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE),ok);
            pane.lookupButton(ok).setStyle("-fx-background-color:"+WINE+";-fx-text-fill:white;-fx-padding:9 16;-fx-background-radius:8;");
            if(dialog.showAndWait().orElse(null)!=ok)return;
            trackingGroup="Toutes";selectedId="";historyVisible=false;
            load(c->{
                var capacity=query(c,"SELECT nombre_places FROM offres WHERE id=? AND statut='VALIDEE' AND date_limite>=CURRENT_DATE AND nombre_places>0 FOR UPDATE",oid);
                if(capacity.isEmpty()||query(c,"SELECT id FROM candidatures WHERE offre_id=? AND statut='ACCEPTEE' FOR UPDATE",oid).size()>=Integer.parseInt(capacity.getFirst().s("nombre_places"))
                    ||!query(c,"SELECT id FROM candidatures WHERE etudiant_id=? AND offre_id=? FOR UPDATE",sid,oid).isEmpty())throw new SQLException("Offre complète, fermée ou candidature existante");
                update(c,"INSERT INTO candidatures(etudiant_id,offre_id,lettre_motivation,cv) VALUES(?,?,?,?)",sid,oid,text,cv.isBlank()?null:cv);
            },btnCandidatures,()->{
                if(layers.getChildren().getFirst() instanceof ScrollPane sp && sp.getContent() instanceof VBox list){
                    var note=tag("✓   Candidature enregistrée · "+company,"#505e33","#e6ebd9");
                    list.getChildren().add(0,note);
                    var fade=new javafx.animation.FadeTransition(javafx.util.Duration.millis(350),note);
                    fade.setFromValue(0);fade.setToValue(1);fade.play();
                }
            });
        });
        send.setMinHeight(40);form.getChildren().add(line(gap(),send));
    }
    private String stamp(String raw){
        if(raw.isBlank())return "Date inconnue";
        try{return LocalDateTime.parse(raw.replace(' ','T')).format(DateTimeFormatter.ofPattern("d MMM yyyy 'à' HH:mm",Locale.FRENCH));}
        catch(DateTimeException e){return raw;}
    }
    private String status(Row a){
        return switch(a.s("statut")){
            case "DEPOSEE" -> "Déposée";
            case "PRESELECTIONNEE" -> "Présélectionnée";
            case "ENTRETIEN" -> "Entretien";
            case "ACCEPTEE" -> "Acceptée";
            case "REFUSEE" -> "Refusée";
            case "RETIREE" -> "Retirée";
            default -> "À vérifier";
        };
    }
    private String trackingGroup="Toutes";
    private VBox trackSide(){
        var box=surface(heading("Mon parcours"));
        for(String code:List.of("DEPOSEE","PRESELECTIONNEE","ENTRETIEN","ACCEPTEE","REFUSEE","RETIREE")){
            var rows=data.applications.stream().filter(a->a.s("statut").equals(code)).toList();
            if(rows.isEmpty())continue;
            box.getChildren().add(line(muted(status(rows.getFirst())),gap(),tag(""+rows.size(),"#505e33","#e6ebd9")));
        }
        if(data.applications.isEmpty())box.getChildren().add(muted("Aucune candidature déposée"));
        box.getChildren().addAll(new Separator(),line(muted("Offres disponibles"),gap(),heading(""+data.offers.size())),
            line(muted("Stages favoris"),gap(),heading(""+data.offers.stream().filter(this::fav).count())),
            action("Explorer les stages  →",true,()->show(btnOffres)));
        return new VBox(14,heading(data.student.s("ecole")),box);
    }
    private void upcoming(VBox v){
        var offers=data.offers.stream().filter(o->!sentFor(o)).sorted(Comparator.comparing(o->o.s("date_limite"))).limit(3).toList();
        if(offers.isEmpty())return;
        var box=surface(line(heading("Dates limites à venir"),gap(),action("Toutes les offres  →",false,()->show(btnOffres))));
        for(var o:offers)box.getChildren().add(line(tag(date(o.s("date_limite")),"#704524","#f3e6d3"),
            new VBox(3,ink(o.s("titre"),14,WINE,true),muted(o.s("raison_sociale")+" · "+o.s("ville"))),gap(),action("Voir l’offre",false,()->detail(o))));
        v.getChildren().add(box);
    }
    private String selectedId="";
    private boolean historyVisible;
    private void follow(Row offer){
        selectedId=data.applications.stream().filter(a->a.s("offre_id").equals(offer.s("id"))).map(a->a.s("id")).findFirst().orElse("");
        trackingGroup="Toutes";historyVisible=false;show(btnCandidatures);
    }
    private void applications(){
        var v=atlasPage("Mes candidatures");
        var list=new VBox(10);var buttons=line();buttons.setSpacing(5);
        var left=surface(buttons,line(gap(),action("↻  Actualiser",false,this::refresh)),new Separator(),list);
        var rows=data.applications;
        List<Row> shown=List.of();int index=0;
        for(String group:List.of("Toutes","En cours","Acceptées","Clôturées")){
            var matches=rows.stream().filter(a->switch(group){
                case "En cours"->Set.of("DEPOSEE","PRESELECTIONNEE","ENTRETIEN").contains(a.s("statut"));
                case "Acceptées"->a.s("statut").equals("ACCEPTEE");
                case "Clôturées"->Set.of("REFUSEE","RETIREE").contains(a.s("statut"));
                default->true;
            }).toList();
            boolean active=group.equals(trackingGroup);
            var b=wide(action(group+"  "+matches.size(),active,()->{trackingGroup=group;historyVisible=false;applications();}));
            b.setContentDisplay(ContentDisplay.TOP);b.setGraphic(art(List.of("03-Toutes","03-En_cours","03-Acceptees","03-Cloturees").get(index++),21));
            b.setStyle(b.getStyle()+"-fx-padding:12 3;-fx-font-size:14;");buttons.getChildren().add(b);
            if(active)shown=matches;
        }
        var selected=shown.stream().filter(r->r.s("id").equals(selectedId)).findFirst().orElse(shown.isEmpty()?null:shown.getFirst());
        if(selected==null)list.getChildren().addAll(muted("Aucune candidature dans cette catégorie."),action("Toutes les candidatures",false,()->{trackingGroup="Toutes";applications();}));
        for(Row a:shown){
            var title=serif(a.s("titre"),19,WINE);
            var row=surface(line(badge(a.s("raison_sociale")),muted(a.s("raison_sociale")),gap(),serif("›",22,WINE)),title,
                line(icon(muted(a.s("ville")),"02-Lieu"),shortDivider(),icon(muted(mode(a.s("mode_travail"))),"02-Agenda"),gap(),tag(status(a),WINE,a.s("statut").equals("ACCEPTEE")?"#e4e8c6":"#f3e4cb")));
            row.setSpacing(8);row.setStyle(row.getStyle()+"-fx-cursor:hand;"+(selected==a?"-fx-border-color:#db981d;-fx-background-color:#fff3e1;":""));
            row.setOnMouseClicked(e->{selectedId=a.s("id");historyVisible=false;applications();});
            row.setFocusTraversable(true);row.setOnKeyPressed(e->{if(e.getCode()==javafx.scene.input.KeyCode.ENTER){selectedId=a.s("id");historyVisible=false;applications();}});
            list.getChildren().add(row);
        }
        var space=new Region();VBox.setVgrow(space,Priority.ALWAYS);
        left.getChildren().addAll(space,line(icon(muted("Mon parcours\n"+data.student.s("ecole")),"03-Parcours"),gap(),icon(muted(data.offers.size()+" offres"),"03-Offres"),gap(),icon(muted(lblNbFavoris.getText()+" favoris"),"01-Favoris")),wide(action("Explorer les stages  →",true,btnOffres::fire)));
        v.getChildren().add(AtelierEtudiant.columns(List.of(left,selected==null?trackSide():trackingCard(selected)),42,1030));
    }
    private Node step(String title,String when,boolean done,boolean last){
        var dot=new Label();dot.setMinSize(28,28);dot.setMaxSize(28,28);
        if(done){var tick=new SVGPath();tick.setContent("M2 8 L7 13 L17 2");tick.setFill(null);tick.setStroke(javafx.scene.paint.Color.WHITE);tick.setStrokeWidth(2.3);dot.setGraphic(tick);}
        dot.setAccessibleText(done?"Étape réalisée":"Étape non réalisée");dot.setAlignment(Pos.CENTER);
        dot.setStyle(dot.getStyle()+"-fx-background-radius:20;-fx-background-color:"+(done?(historyVisible?"#bd800d":"#788124"):"#f4e7d3")+";");
        var rule=new Region();rule.setMinSize(2,17);rule.setMaxWidth(2);VBox.setVgrow(rule,Priority.ALWAYS);
        if(!last)rule.setStyle("-fx-background-color:"+(historyVisible?"#d59b39":"#788124")+";");
        var axis=new VBox(dot,rule);axis.setAlignment(Pos.TOP_CENTER);
        var body=new VBox(4);body.setMinWidth(0);HBox.setHgrow(body,Priority.ALWAYS);if(!when.isBlank())body.getChildren().add(muted(when));body.getChildren().add(serif(title,19,WINE));
        if(title.startsWith("Candidature")){
            body.setStyle("-fx-background-color:"+(title.contains("acceptée")?"#edefd0":"#fff8ef")+";-fx-background-radius:10;-fx-padding:10;");
            VBox.setMargin(body,new javafx.geometry.Insets(0,0,9,0));
        }
        if(!historyVisible&&body.getChildren().size()==2)body.getChildren().add(body.getChildren().removeFirst());var row=line(axis,body);row.setMinHeight(current==stageTab?48:historyVisible?76:70);row.setSpacing(18);if(!historyVisible&&current==btnCandidatures){row.setMaxWidth(255);}row.setAlignment(Pos.TOP_LEFT);return row;
    }
    private boolean preselected(Row a){
        if("PRESELECTIONNEE".equals(a.s("statut")))return true;
        if(data.events.stream().anyMatch(e->a.s("id").equals(e.s("candidature_id"))&&("PRESELECTIONNEE".equals(e.s("statut"))||"PRESELECTIONNEE".equals(e.s("precedent")))))return true;
        String firm=folded(a.s("raison_sociale")),job=folded(a.s("titre"));
        if(firm.isEmpty()||job.isEmpty()||data.applications.stream().filter(r->firm.equals(folded(r.s("raison_sociale")))&&job.equals(folded(r.s("titre")))).count()!=1)return false;
        return data.notes.stream().anyMatch(n->{
            var parts=folded(n.s("message")).split(" *· *");
            return parts.length>=3&&firm.equals(parts[0])&&"preselectionnee".equals(parts[1])&&job.equals(parts[2])
                &&(a.s("date_candidature").isBlank()||n.s("date_creation").compareTo(a.s("date_candidature"))>=0);
        });
    }
    private VBox trackingCard(Row a){
        String code=a.s("statut"),company=a.s("raison_sociale");
        var summary=icon(action("Résumé",!historyVisible,()->{historyVisible=false;applications();}),"04-Resume");
        var history=icon(action("Historique",historyVisible,()->{historyVisible=true;applications();}),"04-Historique");
        for(Button b:List.of(summary,history))b.setStyle("-fx-background-color:transparent;-fx-text-fill:#502b19;-fx-padding:9 16;-fx-font-size:16;"+((b==history)==historyVisible?"-fx-border-width:0 0 3 0;-fx-border-color:#cf911b;":""));
        var top=dark(line(company.equals("Atlas Digital")?art("03-Rosace_AD",64):badge(company),divider(),new VBox(4,serif(a.s("titre"),25,"white"),ink(company,17,"#ffeedc",false))),"03-Motif_dossier");
        var card=surface(top,line(summary,history));
        card.setStyle(card.getStyle()+"-fx-padding:0 14 16 14;");
        VBox.setMargin(top,new javafx.geometry.Insets(0,-14,0,-14));top.setStyle("-fx-background-radius:15 15 0 0;");
        if(!historyVisible){var tab=(HBox)card.getChildren().get(1);tab.setMaxHeight(26);tab.setAlignment(Pos.CENTER_RIGHT);summary.setManaged(false);summary.setVisible(false);history.setStyle("-fx-background-color:transparent;-fx-font-size:14;-fx-text-fill:#704327;-fx-padding:2;");}
        card.setMinHeight(585);
        var timeline=new VBox(0);VBox.setVgrow(timeline,Priority.ALWAYS);
        if(historyVisible){
            var events=data.events.stream().filter(r->r.s("candidature_id").equals(a.s("id"))&&!r.s("statut").equals("DEPOSEE")).toList();
            if(events.isEmpty()&&!code.equals("DEPOSEE"))timeline.getChildren().add(step(status(a),stamp(a.s("date_modification")),true,false));
            for(var r:events)timeline.getChildren().add(step("Candidature "+status(r).toLowerCase(Locale.FRENCH),stamp(r.s("date_changement")),true,false));
            timeline.getChildren().add(step("Candidature déposée",stamp(a.s("date_candidature")),true,true));
        }else{
            int pos=switch(code){case "ENTRETIEN"->2;case "PRESELECTIONNEE"->1;case "ACCEPTEE","REFUSEE","RETIREE"->3;default->0;};
            timeline.setAlignment(Pos.CENTER);
            
            int k=0;
            for(String text:List.of("Dépôt","Présélection","Entretien","Décision")){
                boolean occurred= k==0 || k==pos || (k==2&&(!a.s("rdv").isBlank()||data.events.stream().anyMatch(e->e.s("candidature_id").equals(a.s("id"))&&e.s("statut").equals("ENTRETIEN")))) || (k==1&&preselected(a));
                timeline.getChildren().add(step(text,k==0?stamp(a.s("date_candidature")):k==2&&!a.s("rdv").isBlank()?stamp(a.s("rdv")):"",occurred,k==3));k++;
            }
            timeline.getChildren().add(tag(switch(code){
                case "ACCEPTEE"->"Votre candidature a été acceptée par "+company+".";
                case "REFUSEE"->"Candidature refusée par "+company+".";
                case "RETIREE"->"Vous avez retiré votre candidature.";
                case "ENTRETIEN"->"Consultez Mes entretiens pour les modalités.";
                case "PRESELECTIONNEE"->"Votre dossier a été présélectionné.";
                default->"En attente de la réponse de "+company+".";
            },WINE,code.equals("ACCEPTEE")?"#eeefd9":"#fbeddc"));var note=(Label)timeline.getChildren().getLast();note.setGraphic(art("03-Confirmation",38));note.setGraphicTextGap(15);note.setMaxWidth(Double.MAX_VALUE);note.setAlignment(Pos.CENTER);note.setStyle(note.getStyle()+"-fx-font-family:'Liberation Serif';-fx-font-size:23;-fx-padding:14;-fx-background-radius:10;");
        }
        card.getChildren().add(timeline);

        var dossier=new VBox(10);dossier.setManaged(false);dossier.setVisible(false);
        dossier.getChildren().add(ink("Historique du dossier",15,WINE,true));
        dossier.getChildren().add(ink("Dépôt  ·  "+stamp(a.s("date_candidature")),13,"#53403b",false));
        if(!a.s("date_modification").isBlank()&&!a.s("date_modification").equals(a.s("date_candidature")))
            dossier.getChildren().add(ink("Dernière modification  ·  "+stamp(a.s("date_modification")),13,"#53403b",false));
        dossier.getChildren().addAll(ink("Lettre de motivation",15,WINE,true),ink(a.s("lettre_motivation").isBlank()?"Aucune lettre jointe.":a.s("lettre_motivation"),14,"#492e1c",false));
        if(!a.s("cv").isBlank()){
            var f=new java.io.File(a.s("cv"));
            dossier.getChildren().add(line(tag("PDF",WINE,"#f8e6df"),ink(f.getName(),13,WINE,true),gap(),action("Consulter",false,()->{
                if(!pdf(f)){info("CV indisponible sur cet ordinateur.");return;}
                try{java.awt.Desktop.getDesktop().open(f);}catch(Exception e){info("Impossible d’ouvrir ce PDF.");}
            })));
        }else dossier.getChildren().add(ink("Aucun CV joint.",13,WINE,false));
        var toggle=action("Voir mon dossier  ↓",true,()->{});
        toggle.setOnAction(e->{boolean open=!dossier.isVisible();dossier.setVisible(open);dossier.setManaged(open);toggle.setText(open?"Masquer le dossier  ↑":"Voir mon dossier  ↓");});
        var foot=line();
        if(Set.of("DEPOSEE","PRESELECTIONNEE").contains(code))
            foot.getChildren().add(action("Retirer",false,()->{
                var alert=new Alert(Alert.AlertType.CONFIRMATION);
                alert.initOwner(mainArea.getScene().getWindow());alert.setTitle("Internova · Retrait");
                alert.setHeaderText("Retirer votre candidature à "+a.s("titre")+" ?");
                alert.setContentText("Le retrait est définitif. Vous ne pourrez plus postuler à cette offre.");
                var yes=new ButtonType("Retirer définitivement");
                alert.getButtonTypes().setAll(ButtonType.CANCEL,yes);
                alert.getDialogPane().setStyle("-fx-background-color:#fff8f1;");
                alert.getDialogPane().lookupButton(yes).setStyle("-fx-background-color:"+WINE+";-fx-text-fill:white;");
                if(alert.showAndWait().orElse(ButtonType.CANCEL)==yes){
                    trackingGroup="Toutes";
                    load(c->{update(c,"UPDATE candidatures SET statut='RETIREE' WHERE id=? AND etudiant_id=? AND statut=?",a.s("id"),a.s("etudiant_id"),code);
                        update(c,"INSERT INTO historique_candidatures(candidature_id,ancien_statut,nouveau_statut,modifie_par) VALUES(?,?,?,?)",a.s("id"),code,"RETIREE",data.student.s("utilisateur_id"));
                    },btnCandidatures);
                }
            }));
        foot.getChildren().add(wide(toggle));
        if(historyVisible&&code.equals("ACCEPTEE")){
            var go=wide(action("Accéder à mon stage  →",true,()->{stageId=a.s("id");show(stageTab);}));
            go.setStyle(go.getStyle()+"-fx-background-color:#bd7d00;");foot.getChildren().add(go);
        }
        card.getChildren().addAll(foot,dossier);return card;
    }
    private VBox atlasPage(String name){
        var body=page("");body.setStyle("-fx-padding:15 20;-fx-background-color:#fcf6ee;");body.setSpacing(12);
        body.getChildren().setAll(banner(name));return body;
    }
    private VBox surface(Node... children){
        var box=new VBox(10,children);
        box.setStyle("-fx-padding:14;-fx-background-color:#fffbf6;-fx-background-radius:16;-fx-border-radius:16;-fx-border-color:#efdbca;");
        return box;
    }
    private Label heading(String text){
        var t=ink(text,20,WINE,false);t.setStyle(t.getStyle()+"-fx-font-family:'Liberation Serif';");return t;
    }
    private Label muted(String t){return ink(t,13,"#70574e",false);}
    private void settings(){
        var v=atlasPage("Paramètres");
        var s=data.student;
        var remote=new CheckBox("Afficher uniquement les stages à distance dans Offres");
        remote.setSelected(prefs.getBoolean("remote",false));
        var choice=new ComboBox<String>();choice.getItems().addAll("Date limite","Indemnité décroissante","Date de début");
        choice.setValue(prefs.get("order","Date limite"));
        choice.setStyle("-fx-background-color:#faefe4;-fx-padding:4;-fx-background-radius:8;");
        var badge=new CheckBox("Afficher le point des notifications non lues");
        badge.setSelected(prefs.getBoolean("dot",true));
        var result=ink("",13,"#505e33",true);
        remote.setWrapText(true);badge.setWrapText(true);
        remote.setOnAction(e->result.setText("À enregistrer"));badge.setOnAction(e->result.setText("À enregistrer"));
        choice.setOnAction(e->result.setText("À enregistrer"));
        var identity=new VBox(15,person(45),serif("Mon compte",24,"white"),rule(),icon(ink(s.s("prenom")+" "+s.s("nom"),15,"white",false),"11-Compte"),icon(ink("Étudiant",14,"white",false),"11-Etudiant"),icon(ink(s.s("ecole"),14,"white",false),"11-Ecole"),icon(ink(mail,13,"white",false),"11-Email"),new Separator(),wide(action("Modifier mon profil",false,btnProfil::fire)),wide(action("Gérer mon CV",false,btnCV::fire)),wide(action("Déconnexion",false,btnDeconnexion::fire)));
        identity.setAlignment(Pos.CENTER);
        var account=dark(identity,"11-Motif_HD");account.setMinHeight(588);identity.setSpacing(16);
        var searchOptions=surface(icon(heading("Recherche de stages"),"01-Loupe"),new Separator(),switchRow(remote),line(muted("Tri par défaut"),gap(),choice),new Separator(),icon(heading("Notifications"),"01-Cloche"),switchRow(badge),muted("Ces préférences sont enregistrées pour ce compte sur cet ordinateur."));
        var security=surface(icon(heading("Sécurité"),"12-Bouclier"),new Separator(),line(muted("Gérez votre mot de passe pour sécuriser votre compte."),gap(),icon(action("Modifier le mot de passe",false,this::password),"12-Cadenas")));
        searchOptions.setSpacing(19);security.setSpacing(18);var options=new VBox(16,searchOptions,security,result,line(action("↻  Actualiser les données",false,this::refresh),gap(),
                action("Valeurs par défaut",false,()->{remote.setSelected(false);badge.setSelected(true);choice.setValue("Date limite");result.setText("À enregistrer");}),gap(),
                action("Enregistrer",true,()->{
                    prefs.putBoolean("remote",remote.isSelected());prefs.putBoolean("dot",badge.isSelected());
                    sort=choice.getValue();prefs.put("order",sort);filters.remove("mode_travail");
                    notificationDot.setVisible(badge.isSelected()&&(pendingReminder||data.notes.stream().anyMatch(n->n.s("lu").equals("0"))));
                    try{prefs.flush();result.setText("✓ Enregistré");}catch(Exception ex){result.setText("Sauvegarde impossible");}
                })));
        v.getChildren().add(AtelierEtudiant.columns(List.of(account,options),28,925));
    }
    private HBox switchRow(CheckBox field){
        var b=new ToggleButton();b.setAccessibleText(field.getText());b.selectedProperty().bindBidirectional(field.selectedProperty());
        var knob=new Circle(9,javafx.scene.paint.Color.WHITE);b.setGraphic(knob);
        Runnable paint=()->{b.setAlignment(b.isSelected()?Pos.CENTER_RIGHT:Pos.CENTER_LEFT);b.setStyle("-fx-padding:3;-fx-background-radius:18;-fx-background-color:"+(b.isSelected()?"#cb8500":"#dccfc0")+";");};
        b.selectedProperty().addListener((o,a,c)->paint.run());paint.run();b.setPrefWidth(48);
        b.setOnAction(e->field.getOnAction().handle(e));return line(ink(field.getText(),15,WINE,false),gap(),b);
    }
    private boolean unreadOnly;
    private void notifications(){
        var nt=serif("Notifications",36,WINE);nt.setStyle(nt.getStyle()+"-fx-font-style:italic;");var v=new VBox(16,line(nt,gap(),action("×",false,this::closeLayer)));
        v.setStyle("-fx-padding:20;-fx-background-color:#fffbf5;");
        long n=data.notes.stream().filter(r->r.s("lu").equals("0")).count();
        var bar=new FlowPane(8,7);bar.setPrefWrapLength(370);
        bar.setPrefWrapLength(435);
        bar.getChildren().addAll(action("Toutes   "+data.notes.size(),!unreadOnly,()->{unreadOnly=false;notifications();}),
            action("Non lues   "+n,unreadOnly,()->{unreadOnly=true;notifications();}),action("↻  Actualiser",false,()->load(null,btnNotifications)));
        if(n>0)bar.getChildren().add(action("Tout marquer comme lu",false,()->{
            var ids=data.notes.stream().filter(r->r.s("lu").equals("0")).map(r->r.s("id")).toList();
            String uid=data.student.s("utilisateur_id");
            load(c->{try(var p=c.prepareStatement("UPDATE notifications SET lue=1 WHERE id=? AND utilisateur_id=? AND lue=0")){
                for(String id:ids){p.setString(1,id);p.setString(2,uid);p.addBatch();}p.executeBatch();
            }},btnNotifications);
        }));
        var refresh=bar.getChildren().remove(2);
        refresh.setStyle("-fx-padding:4;-fx-background-color:transparent;-fx-text-fill:#63351c;");
        var all=bar.getChildren().size()>2?bar.getChildren().remove(2):new Region();
        for(Node b:bar.getChildren())b.setStyle(b.getStyle()+"-fx-background-radius:24;-fx-border-radius:24;-fx-padding:7 17;-fx-font-size:16;");
        var buttons=line(bar,gap(),all);bar.setPrefWrapLength(245);v.getChildren().add(buttons);
        var x=((HBox)v.getChildren().getFirst()).getChildren().getLast();x.setStyle("-fx-background-color:transparent;-fx-font-size:27;-fx-text-fill:#522819;-fx-padding:0 5;");
        String day="";
        for(Row r:data.notes){
            boolean fresh=r.s("lu").equals("0");if(unreadOnly&&!fresh)continue;
            var raw=r.s("date_creation");
            if(raw.length()>=10&&!raw.substring(0,10).equals(day)){
                day=raw.substring(0,10);var now=LocalDate.now(ZoneId.of("Africa/Casablanca"));
                v.getChildren().add(heading(day.equals(now.toString())?"Aujourd’hui":day.equals(now.minusDays(1).toString())?"Hier":date(day)));
            }
            var foot=new FlowPane(7,6);foot.setPrefWrapLength(375);foot.setMinWidth(0);Tooltip.install(foot,new Tooltip(stamp(raw)));
            if(r.s("titre").startsWith("Rappel"))foot.getChildren().add(action("Mes favoris",false,()->show(btnFavoris)));
            else if(r.s("titre").toLowerCase(Locale.FRENCH).contains("accept")&&data.applications.stream().anyMatch(a->a.s("statut").equals("ACCEPTEE")))foot.getChildren().add(action("Voir mon stage",true,stageTab::fire));
            else if(folded(r.s("titre")).contains("offre")){
                var found=data.offers.stream().filter(o->!o.s("titre").isBlank()&&folded(r.s("message")).contains(folded(o.s("titre")))).toList();
                if(found.size()==1)foot.getChildren().add(action("Voir l’offre  →",true,()->{show(btnOffres);detail(found.getFirst());}));
                else foot.getChildren().add(action("Voir les offres",true,btnOffres::fire));
            }
            else if(folded(r.s("titre")).contains("entretien"))foot.getChildren().add(action("Mes entretiens",true,btnEntretiens::fire));
            else foot.getChildren().add(action("Mes candidatures",false,()->show(btnCandidatures)));
            var marker=action("●",false,()->load(c->update(c,"UPDATE notifications SET lue=1 WHERE id=? AND utilisateur_id=?",r.s("id"),data.student.s("utilisateur_id")),btnNotifications));
            marker.setVisible(fresh);marker.setAccessibleText("Marquer comme lue");marker.setTooltip(new Tooltip("Marquer comme lue"));marker.setStyle("-fx-padding:0;-fx-text-fill:#cb8909;-fx-background-color:transparent;-fx-font-size:19;");
            for(Node node:foot.getChildren())node.setStyle(node.getStyle()+"-fx-padding:5 24;-fx-background-radius:20;-fx-border-radius:20;-fx-font-size:16;");
            var content=new VBox(5,line(heading(r.s("titre")),gap(),marker),ink(r.s("message"),15,"#492e1c",false),foot);
            content.setMinWidth(0);HBox.setHgrow(content,Priority.ALWAYS);
            var entry=line(art(folded(r.s("titre")).contains("accept")?"09-Toque":"09-Mallette",53),divider(),content);
            entry.setSpacing(18);entry.setPadding(new javafx.geometry.Insets(4,2,4,5));v.getChildren().addAll(new Separator(),entry);
        }
        if(v.getChildren().size()==2)v.getChildren().add(heading("Vous êtes à jour"));
        var options=icon(action("Préférences de notification    ›",false,btnParametres::fire),"09-Preferences");
        options.setStyle("-fx-font-size:16;-fx-background-color:transparent;-fx-text-fill:#522819;");
        v.getChildren().addAll(new Separator(),line(options,gap(),refresh));
        var drawer=new ScrollPane(v);drawer.setFitToWidth(true);drawer.setMaxWidth(535);drawer.setStyle("-fx-background:#fffbf5;-fx-background-color:#fffbf5;");
        overlay(drawer,true);
    }
    private String appointment(Row a){return a.s("rdv").isBlank()?prefs.get("rdv"+a.s("id"),""):a.s("rdv");}
    private void meetings(){
        var v=atlasPage("Mes entretiens");
        var rows=data.applications.stream().filter(this::interview).sorted(Comparator.comparing(a->appointment(a).isEmpty()?"9999":appointment(a))).toList();
        
        var open=icon(action("Agenda planner",false,()->{}),"01-Calendrier");
        var notifyAction=action("Notifications",false,btnNotifications::fire);var outline=new SVGPath();outline.setContent(((SVGPath)btnNotifications.getGraphic()).getContent());outline.setFill(null);outline.setStroke(javafx.scene.paint.Color.web("#633419"));outline.setStrokeWidth(2.3);outline.setScaleX(.55);outline.setScaleY(.55);var dot=new Circle(3,javafx.scene.paint.Color.web("#df9400"));dot.visibleProperty().bind(notificationDot.visibleProperty());var badgeIcon=new StackPane(outline,dot);StackPane.setAlignment(dot,Pos.TOP_RIGHT);notifyAction.setGraphic(badgeIcon);v.getChildren().add(line(wide(open),wide(notifyAction),wide(icon(action("Actualiser",false,this::refresh),"07-Actualiser"))));
        if(rows.isEmpty()){
            var follow=action("Suivre mes candidatures  →",true,()->show(btnCandidatures));follow.setPrefWidth(370);
            var empty=surface(art("07-Fauteuils",338),serif("Aucun entretien signalé",26,WINE),muted("0 entretien"),follow);
            empty.setStyle(empty.getStyle()+"-fx-padding:6 12 12 12;");empty.setAlignment(Pos.CENTER);empty.setSpacing(4);v.getChildren().add(empty);
        }
        for(Row a:rows){
            String key="rdv"+a.s("id"),saved=prefs.get(key,"");
            var day=new DatePicker();day.setEditable(false);day.setPromptText("Choisir une date");day.setPrefWidth(165);
            var time=new TextField();time.setPromptText("14:30");time.setPrefWidth(84);time.setAccessibleText("Heure de l’entretien");
            if(!saved.isBlank()){var dt=LocalDateTime.parse(saved);day.setValue(dt.toLocalDate());time.setText(dt.toLocalTime().toString());}
            var notes=new TextArea(prefs.get(key+"notes",""));notes.setWrapText(true);notes.setPrefRowCount(3);notes.setPromptText("Lieu, contact, questions à préparer…");
            for(var field:List.of(time,notes))field.setStyle("-fx-background-color:#e5cbb7,white;-fx-background-insets:0,1;-fx-background-radius:8;-fx-padding:8;");
            var result=ink("",12,WINE,true);
            day.valueProperty().addListener((obs,b,c)->result.setText("À enregistrer"));
            time.textProperty().addListener((obs,b,c)->result.setText("À enregistrer"));
            notes.textProperty().addListener((obs,b,c)->result.setText("À enregistrer"));
            var card=surface(line(heading(a.s("titre")),gap(),tag(saved.isBlank()?"Date à préciser":stamp(saved),"#505e33","#e6ebd9")),muted(a.s("raison_sociale")+" · "+a.s("ville")),new Separator(),
                ink("Mon mémo personnel",15,WINE,true),muted("Recopiez la date communiquée par l’entreprise. Ce mémo reste sur cet ordinateur et ne confirme aucun rendez-vous."),
                line(muted("Date"),day,muted("Heure"),time),notes,line(result,gap(),action("Effacer",false,()->{day.setValue(null);time.clear();notes.clear();result.setText("À enregistrer");}),
                action("Enregistrer le mémo",true,()->{
                    String t=time.getText().strip();
                    if(notes.getLength()>2000){result.setText("2 000 caractères maximum.");return;}
                    if(day.getValue()==null&&!t.isEmpty()||day.getValue()!=null&&!t.matches("([01][0-9]|2[0-3]):[0-5][0-9]")){result.setText("Date et heure au format 14:30 requises.");return;}
                    if(day.getValue()==null)prefs.remove(key);else prefs.put(key,day.getValue()+"T"+t);
                    prefs.put(key+"notes",notes.getText());
                    try{prefs.flush();show(btnEntretiens);}catch(Exception ex){result.setText("Sauvegarde impossible");}
                })));
            if(!a.s("rdv").isBlank()){
                card.getChildren().set(0,line(heading(a.s("titre")),gap(),tag("Planifié","#505e33","#e6ebd9")));
                card.getChildren().set(4,ink("Les notes sont privées et restent sur ce Mac.",13,WINE,false));
                card.getChildren().set(5,ink(stamp(a.s("rdv"))+" (Maroc) · "+a.s("lieu"),15,WINE,true));
            }
            v.getChildren().add(card);
        }
        if(rows.isEmpty())data.applications.stream().filter(a->Set.of("DEPOSEE","PRESELECTIONNEE").contains(a.s("statut"))).findFirst().ifPresent(a->
            v.getChildren().add(surface(line(heading("Dernière candidature en cours"),gap(),tag(status(a),"#515735","#e6ebd9")),
                line(badge(a.s("raison_sociale")),muted(a.s("titre")+" · "+a.s("raison_sociale")),gap(),action("Suivre le dossier  →",true,()->{selectedId=a.s("id");historyVisible=false;trackingGroup="Toutes";show(btnCandidatures);})))));
        var tasks=List.of("Relire les missions du stage et ma lettre","Préparer un exemple de projet et ma contribution","Noter deux questions pour le recruteur");
        var counter=tag("","#515735","#e6ebd9");
        var prep=surface(line(heading("Ma préparation"),gap(),counter));prep.setSpacing(6);
        var checks=new ArrayList<CheckBox>();
        Runnable score=()->counter.setText(checks.stream().filter(CheckBox::isSelected).count()+" / "+tasks.size());
        for(String text:tasks){
            var check=new CheckBox(text);String key="prep"+checks.size();check.setSelected(prefs.getBoolean(key,false));checks.add(check);
            check.setOnAction(e->{prefs.putBoolean(key,check.isSelected());score.run();});prep.getChildren().add(check);
        }
        score.run();prep.getChildren().add(line(muted("Liste personnelle enregistrée sur cet appareil"),gap(),action("Réinitialiser",false,()->{
            for(int i=0;i<checks.size();i++){checks.get(i).setSelected(false);prefs.remove("prep"+i);}score.run();})));
        v.getChildren().add(prep);
        var dates=new TreeMap<LocalDate,List<String>>();
        for(var a:rows){String dt=appointment(a);if(dt.length()>=16)dates.computeIfAbsent(LocalDate.parse(dt.substring(0,10)),key->new ArrayList<>()).add(dt.substring(11,16)+"  "+a.s("raison_sociale"));}
        var agenda=AtelierEtudiant.tail(v,1);agenda.setSpacing(8);
        var controls=agenda.getChildren().remove(0);
        var monthPanel=AtelierEtudiant.calendar(dates);
        open.setOnAction(e->((Button)((HBox)monthPanel.getChildren().getFirst()).getChildren().get(1)).fire());
        v.getChildren().add(AtelierEtudiant.columns(List.of(new VBox(18,controls,monthPanel),agenda),47,915));
    }
    private int favoriteGroup;
    private boolean sentFor(Row o){return data.applications.stream().anyMatch(a->a.s("offre_id").equals(o.s("id")));}
    private void favoritesBar(VBox v){
        var all=data.offers.stream().filter(this::fav).toList();
        long sent=all.stream().filter(this::sentFor).count();
        var bar=new FlowPane(8,7);bar.setPrefWrapLength(400);
        var titles=List.of("Toutes   "+all.size(),"À postuler   "+(all.size()-sent),"Déjà postulé   "+sent);
        for(int i=0;i<3;i++){int index=i;bar.getChildren().add(action(titles.get(i),i==favoriteGroup,()->{favoriteGroup=index;show(btnFavoris);}));}
        v.getChildren().add(bar);
        if(all.isEmpty()){v.getChildren().add(surface(heading("Votre sélection de stages"),muted("Cliquez sur le cœur d’une offre pour la retrouver ici. Seules les offres ouvertes apparaissent."),action("Explorer les offres",true,()->show(btnOffres))));upcoming(v);AtelierEtudiant.split(v,1,trackSide());return;}
        all.stream().filter(r->!sentFor(r)).min(Comparator.comparing(r->r.s("date_limite"))).ifPresent(r->{
            if(favoriteGroup!=2){
                var strip=new VBox(10,serif(r.s("titre"),32,"white"),ink("Prochaine échéance · "+date(r.s("date_limite")),17,"#f5c152",false),
                    action("Voir l’offre  →",false,()->detail(r)));
                strip.setAlignment(Pos.CENTER_LEFT);
                var feature=hero(strip,"Sablier_avec_fond",196,.38);
                var bell=icon(action("Rappel",false,()->reminder(r)),"06-Cloche_rappel");
                bell.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);bell.setAccessibleText("Rappel de candidature");
                bell.setTooltip(new Tooltip("Rappel de candidature"));
                bell.setStyle("-fx-background-color:#f6bf48;-fx-background-radius:24;-fx-padding:8;-fx-cursor:hand;");
                StackPane.setAlignment(bell,Pos.TOP_RIGHT);bell.translateXProperty().bind(feature.widthProperty().multiply(-.23));bell.setTranslateY(12);
                feature.getChildren().add(bell);v.getChildren().add(1,feature);
            };
        });
    }
    private final Circle portrait=new Circle(16);
    private javafx.scene.image.Image photo(String path){
        if(path.isBlank())return null;
        var file=new java.io.File(path);
        if(!file.isFile()||file.length()>10000000)return null;
        var img=new javafx.scene.image.Image(file.toURI().toString(),320,320,true,true);
        return img.isError()?null:img;
    }
    private void paint(Circle circle,javafx.scene.image.Image img){
        double w=img.getWidth(),h=img.getHeight(),side=Math.min(w,h);
        var crop=new javafx.scene.image.WritableImage(img.getPixelReader(),(int)((w-side)/2),(int)((h-side)/2),(int)side,(int)side);
        circle.setFill(new javafx.scene.paint.ImagePattern(crop));
        circle.setStroke(javafx.scene.paint.Color.web("#cfaa64"));
    }
    private void avatar(Row s){
        if(!(lblInitiales.getParent() instanceof StackPane pane))return;
        var img=photo(s.s("photo"));
        pane.getChildren().remove(portrait);
        lblInitiales.setVisible(img==null);
        if(img!=null){paint(portrait,img);portrait.setMouseTransparent(true);pane.getChildren().add(portrait);}
    }
    private boolean pdf(java.io.File file){
        if(!file.isFile()||!file.getName().toLowerCase(Locale.ROOT).endsWith(".pdf"))return false;
        try(var in=new java.io.FileInputStream(file)){
            return new String(in.readNBytes(5),java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-");
        }catch(java.io.IOException ex){return false;}
    }
    private void profile(boolean pick){
        current=btnProfil;
        for(var t:tabs())t.getStyleClass().remove("active");
        btnProfil.getStyleClass().add("active");
        Row s=data.student;
        var v=atlasPage("Mon profil");
        var image=new javafx.beans.property.SimpleStringProperty(s.s("photo"));
        var cv=new javafx.beans.property.SimpleStringProperty(s.s("cv"));
        var circle=new Circle(40);
        var initials=label(lblInitiales.getText(),"offer-title");
        initials.setStyle("-fx-text-fill:white;-fx-font-size:26;");
        var preview=new StackPane(circle,initials);
        var choosePhoto=button("Ajouter une photo",()->{
            var fc=new FileChooser();
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Photo JPG ou PNG","*.jpg","*.jpeg","*.png","*.JPG","*.JPEG","*.PNG"));
            var file=fc.showOpenDialog(mainArea.getScene().getWindow());
            if(file!=null){
                if(photo(file.getAbsolutePath())==null){info("Choisissez une image JPG ou PNG lisible de 10 Mo maximum.");return;}
                image.set(file.getAbsolutePath());
            }
        });
        var removePhoto=button("Retirer",()->image.set(""));
        Runnable render=()->{
            var img=photo(image.get());
            initials.setVisible(img==null);
            if(img==null)circle.setFill(javafx.scene.paint.Color.web("#653c24"));else paint(circle,img);
            choosePhoto.setText(image.get().isBlank()?"Ajouter une photo":"Changer la photo");
            removePhoto.setDisable(image.get().isBlank());
        };
        image.addListener((o,a,b)->render.run());render.run();
        circle.setStroke(javafx.scene.paint.Color.web("#edbf55"));circle.setStrokeWidth(4);
        var progress=new ProgressBar(-profileArc.getLength()/360);progress.setMaxWidth(Double.MAX_VALUE);progress.setStyle("-fx-accent:#ffce63;-fx-pref-height:11;");
        var buttons=line(icon(choosePhoto,"10-Photo"),icon(removePhoto,"10-Retirer"));buttons.setAlignment(Pos.CENTER);
        for(var item:List.of(choosePhoto,removePhoto))item.setStyle("-fx-background-color:#fff7ee;-fx-text-fill:#522c1b;-fx-background-radius:20;-fx-padding:6 9;");
        var portraitBox=new VBox(8,preview,serif(lblNomProfil.getText()+" "+s.s("nom"),22,"white"),
            ink(s.s("filiere")+" · "+s.s("ecole"),13,"#fff4e1",false),icon(ink(mail,13,"white",false),"10-Courriel"),new Separator(),
            line(ink(progress.getProgress()>=.999?"Profil complet":"Profil à compléter",14,"white",false),gap(),tag(lblProgression.getText(),WINE,"#ffd978")),progress,buttons);
        portraitBox.setAlignment(Pos.CENTER);v.getChildren().add(dark(portraitBox,"10-Motif_HG"));
        String[] keys={"nom","prenom","ville","telephone","ecole","filiere","niveau"};
        String[] names={"Nom","Prénom","Ville","Téléphone","École ou université","Filière","Niveau"};
        var fields=new TextField[7];
        GridPane grid=null;
        for(int i=0;i<7;i++){
            if(i==0||i==4){
                grid=new GridPane();grid.setHgap(16);grid.setVgap(12);
                for(int j=0;j<2;j++){var col=new ColumnConstraints();col.setPercentWidth(50);grid.getColumnConstraints().add(col);}
                v.getChildren().add(surface(icon(heading(i==0?"Informations personnelles":"Parcours académique"),i==0?"10-Nom":"10-Toque_etudes"),grid));
            }
            var t=fields[i]=new TextField(s.s(keys[i]));
            var caption=icon(muted(names[i]+(Set.of(0,1,4,5).contains(i)?" *":"")),"10-"+List.of("Nom","Prenom","Ville","Telephone","Etablissement","Livre","Niveau").get(i));
            caption.setLabelFor(t);
            var edit=new Button("",art("10-Crayon",16));edit.setAccessibleText("Modifier "+names[i]);edit.setStyle("-fx-background-color:transparent;");
            edit.setOnAction(e->{t.requestFocus();t.selectAll();});
            t.setStyle("-fx-background-color:#fffbf7;-fx-border-color:#dbbfa3;-fx-border-radius:9;-fx-background-radius:9;-fx-padding:7 35 7 10;-fx-text-fill:#442b25;");
            var inputBox=new StackPane(t,edit);StackPane.setAlignment(edit,Pos.CENTER_RIGHT);
            if(i<4)grid.add(new VBox(4,caption,inputBox),i%2,i/2);
            else{caption.setMinWidth(190);HBox.setHgrow(inputBox,Priority.ALWAYS);grid.add(line(caption,inputBox),0,i-4,2,1);}
        }
        var fileLabel=label("","company-name");
        var choose=button("Choisir un PDF",()->{
            var fc=new FileChooser();fc.setTitle("PDF local sur ce Mac · aucun envoi automatique");fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("CV PDF","*.pdf","*.PDF"));
            var file=fc.showOpenDialog(mainArea.getScene().getWindow());
            if(file!=null){
                if(!pdf(file)){info("Choisissez un fichier PDF lisible.");return;}
                cv.set(file.getAbsolutePath());
            }
        });
        var open=button("Consulter",()->{
            var file=new java.io.File(cv.get());
            if(!pdf(file)){info("PDF introuvable. Sélectionnez à nouveau votre CV.");return;}
            try{java.awt.Desktop.getDesktop().open(file);}catch(Exception ex){info("Impossible d’ouvrir le PDF sur cet ordinateur.");}
        });
        var clear=button("Retirer",()->cv.set(""));
        Runnable refresh=()->{
            boolean empty=cv.get().isBlank();
            fileLabel.setText(empty?"Aucun CV sélectionné":new java.io.File(cv.get()).getName());
            open.setDisable(empty);clear.setDisable(empty);choose.setText(empty?"Choisir un PDF":"Remplacer");
        };
        cv.addListener((o,a,b)->refresh.run());refresh.run();
        for(var b:List.of(choose,open,clear))b.setStyle("-fx-background-color:#fbf0e3;-fx-text-fill:#542d19;-fx-padding:6;-fx-background-radius:14;");
        v.getChildren().add(surface(line(art("10-PDF",31),new VBox(3,heading("Mon CV"),fileLabel)),new FlowPane(7,6,icon(open,"10-Consulter"),icon(choose,"10-Remplacer"),icon(clear,"10-Poubelle")),
            muted("Photo et CV restent sur ce Mac. Retirer détache le fichier sans le supprimer.")));
        var skills=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        skills.addAll(data.skills.getOrDefault("0",List.of()));
        var chips=new FlowPane(8,8);chips.setPrefWrapLength(270);chips.setMinWidth(0);HBox.setHgrow(chips,Priority.ALWAYS);
        var input=new TextField();input.setPromptText("Ex. Python");input.setPrefColumnCount(9);input.setMinWidth(110);
        Runnable paintSkills=()->{
            chips.getChildren().clear();
            for(String skill:skills){
                var chip=action(skill+"  ×",false,()->{});
                chip.setOnAction(e->{skills.remove(skill);chips.getChildren().remove(chip);});chips.getChildren().add(chip);
            }
        };
        paintSkills.run();
        var add=action("+ Ajouter une compétence",false,()->{
            String name=input.getText().strip();
            if(name.isEmpty()||name.length()>100){info("Saisissez entre 1 et 100 caractères.");return;}
            skills.add(name);input.clear();paintSkills.run();
        });
        input.setOnAction(e->add.fire());
        v.getChildren().add(surface(icon(heading("Mes compétences"),"10-Competences"),line(chips,input,add)));
        var save=button("Enregistrer les modifications",()->{
            if(!input.getText().isBlank()){add.fire();if(!input.getText().isBlank())return;}
            var args=new Object[10];
            for(int i=0;i<7;i++){
                String t=fields[i].getText().strip();
                if((Set.of(0,1,4,5).contains(i)&&t.isBlank())||t.length()>new int[]{100,100,100,30,200,150,100}[i]){
                    info("Vérifiez le champ "+names[i]);fields[i].requestFocus();return;
                }
                args[i]=t.isBlank()?null:t;
            }
            if(cv.get().length()>500||image.get().length()>500){info("Chemin de fichier trop long.");return;}
            args[7]=cv.get().isBlank()?null:cv.get();args[8]=image.get().isBlank()?null:image.get();args[9]=s.s("id");
            load(c->{update(c,"UPDATE etudiants SET nom=?,prenom=?,ville=?,telephone=?,ecole=?,filiere=?,niveau=?,cv=?,photo=? WHERE id=?",args);
                try(var del=prepare(c,"DELETE FROM etudiant_competences WHERE etudiant_id=?",args[9])){del.executeUpdate();}
                for(String skill:skills){
                    try(var p=prepare(c,"INSERT INTO competences(nom) VALUES (?) ON DUPLICATE KEY UPDATE id=id",skill)){p.executeUpdate();}
                    try(var p=prepare(c,"INSERT INTO etudiant_competences(etudiant_id,competence_id) SELECT ?,id FROM competences WHERE nom=? ON DUPLICATE KEY UPDATE competence_id=competence_id",args[9],skill)){p.executeUpdate();}
                }
            },btnProfil,()->info("Profil enregistré."));
        });
        save.setStyle("-fx-background-color:#653c24;-fx-text-fill:white;-fx-padding:13 22;-fx-background-radius:10;");
        v.getChildren().add(line(gap(),action("Annuler",false,()->show(btnAccueil)),icon(save,"10-Enregistrer")));
        var panels=v.getChildren();
        var identityPane=panels.remove(1);var cvPane=panels.remove(3);
        var form=AtelierEtudiant.tail(v,1);
        var sidebar=new VBox(11,identityPane,cvPane,line(icon(action("Paramètres",false,btnParametres::fire),"01-Roue"),gap(),icon(action("Déconnexion",false,btnDeconnexion::fire),"01-Sortie")));
        sidebar.setMinWidth(0);
        panels.add(AtelierEtudiant.columns(List.of(sidebar,form),35,960));
        if(pick)choose.fire();
    }
    private void calendar(){
        calendarGrid.getChildren().clear();
        String m=month.format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.FRENCH));
        lblMois.setText(m.substring(0,1).toUpperCase()+m.substring(1));
        int i=0;
        for(String d:List.of("Lun","Mar","Mer","Jeu","Ven","Sam","Dim")){
            var l=label(d,"calendar-weekday");GridPane.setHalignment(l,javafx.geometry.HPos.CENTER);calendarGrid.add(l,i++,0);
        }
        int offset=month.atDay(1).getDayOfWeek().getValue()-1;
        for(int day=1;day<=month.lengthOfMonth();day++){
            var date=month.atDay(day);
            var offers=data.offers.stream().filter(o->o.s("date_limite").equals(date.toString())).toList();
            var meetings=data.applications.stream().filter(this::interview).filter(a->appointment(a).startsWith(date+"T")).map(a->appointment(a).substring(11)+" · "+a.s("titre")).toList();
            var l=label(""+day,"calendar-day");l.setStyle("-fx-cursor:hand;"+(offers.isEmpty()?"":"-fx-underline:true;-fx-font-weight:bold;"));
            if(date.equals(LocalDate.now()))l.getStyleClass().add("today");
            if(!meetings.isEmpty())l.setStyle("-fx-background-color:#653c24;-fx-text-fill:white;-fx-font-weight:bold;-fx-background-radius:18;-fx-cursor:hand;");
            l.setOnMouseClicked(e->info("Agenda du "+date+(meetings.isEmpty()?"":"\n"+String.join("\n",meetings))+"\n"+(offers.isEmpty()?"Aucune offre à échéance.":String.join("\n",offers.stream().map(o->o.s("titre")).toList()))));
            GridPane.setHalignment(l,javafx.geometry.HPos.CENTER);
            int pos=offset+day-1;calendarGrid.add(l,pos%7,1+pos/7);
        }
    }
    private final Button stageTab=new Button("Mon stage");
    private String stageId="";
    private Node compatibility(Row o){
        double value=score(o);if(value<0)return muted("Compétences non précisées");
        var bar=new ProgressBar(value);bar.setStyle("-fx-accent:#d98d09;-fx-pref-height:8;");bar.setMinWidth(32);
        bar.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(bar,Priority.ALWAYS);
        Tooltip.install(bar,new Tooltip(String.join(" · ",data.skills.get(o.s("id")))));
        var needed=skillSet(o.s("id"));var own=skillSet("0");
        var chips=new FlowPane(5,4);chips.setPrefWrapLength(220);chips.setMinWidth(0);
        for(String skill:needed){
            boolean known=own.contains(skill);
            var chip=tag(skill,known?"#46542c":WINE,known?"#e4ebcf":"#f5e5d2");
            chip.setAccessibleText(skill+(known?" · acquise":" · à compléter"));Tooltip.install(chip,new Tooltip(chip.getAccessibleText()));chips.getChildren().add(chip);
        }
        int n=(int)needed.stream().filter(own::contains).count();
        return new VBox(5,chips,line(ink("Correspondance  "+n+"/"+needed.size(),12,WINE,false),bar,ink(Math.round(value*100)+" %",12,WINE,true)));
    }
    private GridPane table(Node... cells){
        var g=new GridPane();g.setMinWidth(0);g.setHgap(4);g.setAlignment(Pos.CENTER_LEFT);
        for(int p:new int[]{4,13,16,10,7,5,8,9,10,18}){var col=new ColumnConstraints();col.setPercentWidth(p);g.getColumnConstraints().add(col);}
        for(int i=0;i<cells.length;i++){if(cells[i] instanceof Region child)child.setMinWidth(0);g.add(cells[i],i,0);}
        g.setStyle("-fx-padding:17 8;-fx-border-color:transparent transparent #efdfcd transparent;");
        return g;
    }
    private Node favoriteRow(Row o){
        var remove=action("",false,()->{prefs.remove("fav"+o.s("id"));prefs.remove("due"+o.s("id"));show(btnFavoris);});
        remove.setGraphic(art("05-Coeur",19));remove.setAccessibleText("Retirer des favoris");remove.setStyle("-fx-font-size:22;-fx-text-fill:#713911;-fx-background-color:transparent;");
        var actions=new FlowPane(5,5);actions.setPrefWrapLength(155);
        var dateBox=new VBox(4,muted(shortDate(o.s("date_limite"))));
        if(sentFor(o))actions.getChildren().add(action("Voir le suivi →",true,()->follow(o)));
        else{
            var bell=action(prefs.getInt("due"+o.s("id"),0)>0?"Modifier":"Rappel",false,()->reminder(o));
            bell.setStyle("-fx-background-color:transparent;-fx-text-fill:#824915;-fx-font-size:11;-fx-padding:0;");
            dateBox.getChildren().add(icon(bell,"06-Cloche_rappel"));
            actions.getChildren().addAll(action("Voir les détails",false,()->detail(o)),action("Postuler",true,()->detail(o,true)));
        }
        for(Node n:actions.getChildren())n.setStyle(n.getStyle()+"-fx-padding:6;-fx-font-size:12;");
        return table(remove,line(badge(o.s("raison_sociale")),muted(o.s("raison_sociale"))),serif(o.s("titre"),16,WINE),muted(o.s("ville")),muted(duration(o)),tag(o.s("type_stage"),WINE,"#fae8d3"),tag(mode(o.s("mode_travail")),WINE,"#ebefd3"),muted(pay(o)),dateBox,actions);
    }
    private void reminder(Row o){
        String key="due"+o.s("id");
        var group=new ToggleGroup();var preview=muted("");
        var panel=surface(line(heading("Rappel de candidature"),gap(),action("×",false,this::closeLayer)),serif(o.s("titre"),17,WINE),muted("Date limite · "+date(o.s("date_limite"))),new Separator());
        panel.setMaxWidth(365);
        for(int days:new int[]{1,3,7}){
            var choice=new RadioButton(days+" jour"+(days==1?"":"s")+" avant");choice.setToggleGroup(group);choice.setUserData(days);choice.setStyle("-fx-text-fill:#532a17;-fx-font-size:15;-fx-mark-color:#cb8500;");
            choice.selectedProperty().addListener((obs,old,on)->{if(on)preview.setText("Notification le "+date(LocalDate.parse(o.s("date_limite")).minusDays(days).toString())+" à 9 h (Maroc) ou à la prochaine ouverture avant clôture.");});
            choice.setSelected(prefs.getInt(key,3)==days);panel.getChildren().add(choice);
        }
        panel.getChildren().addAll(new Separator(),icon(preview,"06-Date"),line(action("Annuler",false,this::closeLayer),wide(action("Activer le rappel",true,()->{
            prefs.putInt(key,(Integer)group.getSelectedToggle().getUserData());show(btnFavoris);checkReminders();
        }))));
        if(prefs.getInt(key,0)>0)panel.getChildren().add(action("Désactiver",false,()->{prefs.remove(key);show(btnFavoris);}));
        overlay(panel,false);
        var cover=(StackPane)layers.getChildren().getLast();cover.getChildren().getFirst().setStyle("-fx-background-color:transparent;");
        var pop=cover.getChildren().getLast();pop.setStyle(pop.getStyle()+"-fx-effect:dropshadow(gaussian,#41211150,20,0,0,5);");
        StackPane.setAlignment(pop,Pos.TOP_RIGHT);StackPane.setMargin(pop,new javafx.geometry.Insets(76,Math.max(12,mainArea.getWidth()*.26),0,0));
    }

    private boolean checking,pendingReminder;
    private void checkReminders(){
        if(checking||closed||data==null)return;
        LocalDateTime now=LocalDateTime.now(ZoneId.of("Africa/Casablanca"));
        var due=data.offers.stream().filter(this::fav).filter(o->!sentFor(o)).filter(o->{
            int days=prefs.getInt("due"+o.s("id"),0);
            var end=LocalDate.parse(o.s("date_limite"));
            return days>0&&!now.toLocalDate().isAfter(end)&&!now.isBefore(end.minusDays(days).atTime(9,0));
        }).toList();
        if(due.isEmpty())return;
        checking=true;
        String uid=data.student.s("utilisateur_id");
        Thread.startVirtualThread(()->{
            var sent=new ArrayList<Row>();
            try(var c=DatabaseConnection.getConnection()){
                for(var o:due){
                    String title="Rappel de candidature";
                    String message=o.s("titre")+" · "+o.s("raison_sociale")+" · Date limite "+date(o.s("date_limite"))+" · Offre "+o.s("id");
                    try(var p=prepare(c,"INSERT INTO notifications(utilisateur_id,titre,message) SELECT ?,?,? FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM notifications WHERE utilisateur_id=? AND titre=? AND message=?) AND EXISTS (SELECT 1 FROM offres WHERE id=? AND statut='VALIDEE' AND date_limite>=CURRENT_DATE) AND NOT EXISTS (SELECT 1 FROM candidatures a JOIN etudiants e ON e.id=a.etudiant_id WHERE e.utilisateur_id=? AND a.offre_id=?)",uid,title,message,uid,title,message,o.s("id"),uid,o.s("id"))){
                        p.executeUpdate();
                    }
                    sent.add(o);
                }
            }catch(SQLException error){error.printStackTrace();}
            Platform.runLater(()->{
                checking=false;
                if(closed)return;
                for(var o:sent)prefs.remove("due"+o.s("id"));
                if(!sent.isEmpty()){
                    pendingReminder=true;
                    notificationDot.setVisible(prefs.getBoolean("dot",true));
                    if(drawerOpen&&!mainArea.isDisabled())load(null,btnNotifications);
                }
            });
        });
    }
    private void password(){
        var form=surface(line(icon(heading("Modifier le mot de passe"),"12-Cadenas"),gap(),action("×",false,this::closeLayer)),new Separator());
        form.setMaxWidth(470);form.setStyle(form.getStyle()+"-fx-background-color:white;-fx-padding:19;");
        var fields=new ArrayList<PasswordField>();
        for(String caption:List.of("Mot de passe actuel","Nouveau mot de passe","Confirmer le nouveau mot de passe")){
            var field=new PasswordField();fields.add(field);
            var visible=new TextField();visible.textProperty().bindBidirectional(field.textProperty());
            var reveal=new ToggleButton("",art("12-Oeil",21));reveal.setAccessibleText("Afficher "+caption);reveal.setStyle("-fx-background-color:transparent;");
            visible.visibleProperty().bind(reveal.selectedProperty());field.visibleProperty().bind(reveal.selectedProperty().not());
            for(var f:List.of(field,visible))f.setStyle("-fx-padding:8 44 8 10;-fx-background-color:#fffbf6;-fx-border-color:#e2c8ae;-fx-border-radius:8;-fx-background-radius:8;");
            var group=new StackPane(field,visible,reveal);StackPane.setAlignment(reveal,Pos.CENTER_RIGHT);
            form.getChildren().addAll(muted(caption),group);
        }
        var message=muted("15 à 128 caractères");form.getChildren().add(message);
        var submit=wide(action("Enregistrer",true,()->{}));
        form.getChildren().add(line(wide(action("Annuler",false,this::closeLayer)),submit));
        overlay(form,false);fields.getFirst().requestFocus();
        submit.setOnAction(e->{
            var candidate=fields.get(1).getText();
            String problem=PasswordValidator.getError(candidate);
            if(!candidate.equals(fields.get(2).getText()))problem="La confirmation est différente.";
            if(fields.getFirst().getText().isBlank())problem="Indiquez le mot de passe actuel.";
            if(problem.isEmpty()&&fields.getFirst().getText().equals(candidate))problem="Choisissez un mot de passe différent.";
            if(!problem.isEmpty()){message.setText(problem);return;}
            closeLayer();
        char[] old=fields.getFirst().getText().toCharArray(),next=fields.get(1).getText().toCharArray();
        fields.forEach(TextField::clear);
        String uid=data.student.s("utilisateur_id");
        load(c->{
            try{
                var u=query(c,"SELECT sel,mot_de_passe_hash FROM utilisateurs WHERE id=? AND actif=1 AND role='ETUDIANT' FOR UPDATE",uid).getFirst();
                if(!PasswordUtil.verifyPassword(old,u.s("sel"),u.s("mot_de_passe_hash")))throw new WrongPassword();
                String salt=PasswordUtil.generateSalt();
                update(c,"UPDATE utilisateurs SET sel=?,mot_de_passe_hash=? WHERE id=?",salt,PasswordUtil.hashPassword(next,salt),uid);
            }finally{Arrays.fill(old,'\0');Arrays.fill(next,'\0');}
        },btnParametres,()->info("Mot de passe modifié. Mettez à jour le mot de passe mémorisé sur ce Mac."));
        });
    }
    private static class WrongPassword extends Exception {private static final long serialVersionUID=1L;}
    private String stageStatus(Row a,LocalDate today){
        return switch(a.s("affectation")){
            case "EN_COURS" -> "En cours";
            case "TERMINEE" -> "Terminé";
            case "ANNULEE" -> "Affectation annulée";
            case "CONFIRMEE" -> today.isBefore(LocalDate.parse(a.s("date_debut")))?"À venir":"Confirmé";
            default -> today.isBefore(LocalDate.parse(a.s("date_debut")))?"À venir":today.isAfter(LocalDate.parse(a.s("date_fin")))?"Terminé":"En cours";
        };
    }
    private void stagePage(){
        var v=atlasPage("Mon stage");
        var accepted=data.applications.stream().filter(a->a.s("statut").equals("ACCEPTEE")).toList();
        if(accepted.isEmpty()){
            v.getChildren().add(surface(heading("Aucun stage accepté"),muted("Votre stage apparaîtra ici après acceptation de votre candidature."),action("Mes candidatures",true,()->show(btnCandidatures))));
            return;
        }
        var a=accepted.stream().filter(r->stageId.equals(r.s("id"))).findFirst().orElse(accepted.getFirst());
        if(accepted.size()>1){
            var choose=new FlowPane(8,8);
            for(var item:accepted)choose.getChildren().add(action(item.s("titre"),a==item,()->{stageId=item.s("id");stagePage();}));
            v.getChildren().add(choose);
        }
        String key="stage"+a.s("id")+".";
        var today=LocalDate.now(ZoneId.of("Africa/Casablanca"));
        var state=stageStatus(a,today);
        var dates=new VBox(7,icon(ink(a.s("ville")+" · "+mode(a.s("mode_travail")),14,"white",false),"08-Ville"),
            icon(ink(shortDate(a.s("date_debut"))+" – "+shortDate(a.s("date_fin")),14,"white",false),"08-Agenda"));
        var stateBadge=tag(state,WINE,"#ffedd2");stateBadge.setMinWidth(Region.USE_PREF_SIZE);
        var companyName=serif(a.s("raison_sociale"),23,"white");companyName.setMinWidth(Region.USE_PREF_SIZE);var job=serif(a.s("titre"),22,"white");job.setMaxWidth(248);HBox.setHgrow(job,Priority.ALWAYS);dates.setAlignment(Pos.CENTER_LEFT);
        var band=dark(line(a.s("raison_sociale").equals("Atlas Digital")?art("08-Rosace_AD",74):badge(a.s("raison_sociale")),divider(),companyName,divider(),job,divider(),dates,divider(),stateBadge,gap(),art("08-Ordinateur_convention",275)),null);
        band.setMinHeight(175);v.getChildren().add(band);
        var tasks=surface(serif("Mes démarches",30,WINE),line(art("08-Etape_faite",36),serif("Offre acceptée",22,WINE)));
        var docs=surface(serif("Mes documents",25,WINE));tasks.setSpacing(20);docs.setSpacing(14);
        for(String doc:List.of("Convention signée","Rapport de stage","Attestation de stage")){
            String k=key+doc;var file=new java.io.File(prefs.get(k,""));
            boolean ok=file.isFile();
            if(doc.equals("Rapport de stage")){
                var confirmed=new ToggleButton("Confirmer la date de début");
                confirmed.setStyle("-fx-font-family:'Liberation Serif';-fx-font-size:22;-fx-padding:0;-fx-background-color:transparent;-fx-text-fill:#512918;-fx-cursor:hand;");
                confirmed.setGraphicTextGap(9);confirmed.setSelected(prefs.getBoolean(key+"start",false));
                confirmed.setGraphic(art(confirmed.isSelected()?"08-Etape_faite":"08-Etape_future",36));
                confirmed.setOnAction(e->{prefs.putBoolean(key+"start",confirmed.isSelected());stagePage();});
                tasks.getChildren().add(line(confirmed));
            }

            var tools=new FlowPane(7,6,action(ok?"Remplacer":"Ajouter un PDF",false,()->{
                var fc=new FileChooser();fc.setTitle("PDF local sur ce Mac · aucun envoi automatique");fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF","*.pdf","*.PDF"));
                var selected=fc.showOpenDialog(mainArea.getScene().getWindow());
                if(selected==null)return;
                if(!pdf(selected)){info("PDF invalide ou trop volumineux.");return;}
                prefs.put(k,selected.getAbsolutePath());stagePage();
            }));
            if(ok)tools.getChildren().add(action("Ouvrir",true,()->{
                try{if(!pdf(file))throw new java.io.IOException();java.awt.Desktop.getDesktop().open(file);}catch(Exception e){info("Ouverture impossible.");}
            }));
            if(!prefs.get(k,"").isEmpty())tools.getChildren().add(action("Détacher",false,()->{prefs.remove(k);stagePage();}));
            boolean convention=doc.startsWith("Convention");
            if(!doc.startsWith("Attestation")){
                var event=serif(convention?"Faire signer la convention":"Déposer le rapport de stage",22,WINE);
                var body=new VBox(8,event);HBox.setHgrow(body,Priority.ALWAYS);
                if(convention&&!ok){var pick=(Button)tools.getChildren().getFirst();body.getChildren().add(icon(action("Déposer la convention",true,pick::fire),"08-Deposer"));body.setStyle("-fx-background-color:#f8ebdb;-fx-background-radius:12;-fx-padding:12 18;");}
                var row=line(art(ok?"08-Etape_faite":convention?"08-Etape_active":"08-Etape_future",36),body);
                tasks.getChildren().add(row);
                if(!convention){
                    var toggle=action(event.getText(),false,()->{tools.setVisible(!tools.isVisible());tools.setManaged(tools.isVisible());});
                    toggle.setStyle("-fx-font-family:'Liberation Serif';-fx-font-size:23;-fx-text-fill:#512918;-fx-background-color:transparent;-fx-padding:0;");
                    body.getChildren().set(0,toggle);tools.setVisible(false);tools.setManaged(false);body.getChildren().add(tools);continue;
                }
            }
            var title=convention?"Convention de stage":doc;
            var expand=action("›",false,()->{});
            expand.setStyle("-fx-background-color:transparent;-fx-text-fill:#512918;-fx-font-size:26;-fx-padding:0 4;");expand.setAccessibleText("Gérer "+title);
            tools.setVisible(false);tools.managedProperty().bind(tools.visibleProperty());
            expand.setOnAction(e->{tools.setVisible(!tools.isVisible());expand.setText(tools.isVisible()?"⌄":"›");});
            docs.getChildren().addAll(new Separator(),line(icon(serif(title,18,WINE),"08-Document"),gap(),
                tag(ok?"Ajouté":convention?"À signer":"À venir",WINE,ok?"#e3eccd":"#fae7c4"),expand),tools);
            if(ok)docs.getChildren().add(muted(file.getName()));
        }
        var contact=new TextField(prefs.get(key+"contact",""));contact.setPromptText("Nom, e-mail ou téléphone");
        
        var contactLabel=muted(contact.getText().isEmpty()?"À renseigner":contact.getText());
        contactLabel.setGraphic(art("08-Contact",44));contactLabel.setGraphicTextGap(12);
        var mentor=surface(serif("Mon encadrant",24,WINE),line(contactLabel,gap(),
            action(contact.getText().isEmpty()?"+  Ajouter un contact":"Modifier le contact",false,()->{
            var dialog=surface(line(heading("Mon encadrant"),gap(),action("×",false,this::closeLayer)),contact,action("Enregistrer le contact",true,()->{
            if(contact.getLength()>500){info("500 caractères maximum.");return;}
            prefs.put(key+"contact",contact.getText().strip());stagePage();
            }));
            dialog.setMaxWidth(420);overlay(dialog,false);
        })));
        var steps=List.copyOf(tasks.getChildren());
        for(int i=1;i<steps.size()-1;i++){
            var from=steps.get(i);var to=steps.get(i+1);
            var path=new Line();path.setManaged(false);path.setMouseTransparent(true);path.setStrokeWidth(2);
            path.setStroke(javafx.scene.paint.Color.web("#cfac71"));
            path.startXProperty().bind(from.layoutXProperty().add(18));path.endXProperty().bind(path.startXProperty());
            path.startYProperty().bind(from.layoutYProperty().add(((Region)from).heightProperty().divide(2)).add(15));
            path.endYProperty().bind(to.layoutYProperty().add(((Region)to).heightProperty().divide(2)).subtract(15));
            tasks.getChildren().addFirst(path);
        }
        mentor.setMinHeight(145);docs.setMinHeight(230);v.getChildren().add(AtelierEtudiant.columns(List.of(tasks,new VBox(18,mentor,docs)),46,820));
    }

}
