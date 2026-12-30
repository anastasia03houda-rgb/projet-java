package ma.emsi.internova.controller;

import java.util.*;
import java.sql.*;
import java.time.*;
import java.time.format.*;
import java.math.BigDecimal;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.*;
import ma.emsi.internova.config.DatabaseConnection;

public final class EntrepriseController {
    static class Row extends HashMap<String,String>{
        private static final long serialVersionUID=1;
        String s(String k){return getOrDefault(k,"");}
    }
    record State(Row firm,List<Row> offers,List<Row> apps,boolean agenda,List<Row> notes){}
    interface Job{void run(Connection c, String owner)throws Exception;}
    static List<Row> rows(Connection c,String sql,Object... args)throws SQLException{
        try(var ps=c.prepareStatement(sql)){
            int i=1;for(Object a:args)ps.setObject(i++,a);
            try(var rs=ps.executeQuery()){
                var out=new ArrayList<Row>();var meta=rs.getMetaData();
                while(rs.next()){
                    var r=new Row();
                    for(int j=1;j<=meta.getColumnCount();j++)r.put(meta.getColumnLabel(j),Objects.toString(rs.getString(j),""));
                    out.add(r);
                }
                return out;
            }
        }
    }
    static void save(Connection c,String sql,Object... args)throws SQLException{
        try(var ps=c.prepareStatement(sql)){
            int i=1;for(Object a:args)ps.setObject(i++,a);
            if(ps.executeUpdate()<1)throw new SQLException("Aucune modification");
        }
    }
    static final String DDL="CREATE TABLE IF NOT EXISTS internova_rdv (candidature_id BIGINT PRIMARY KEY, debut DATETIME NOT NULL, lieu VARCHAR(255) NOT NULL, CONSTRAINT fk_internova_rdv FOREIGN KEY (candidature_id) REFERENCES candidatures(id) ON DELETE CASCADE) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";
    static boolean agenda(Connection c)throws SQLException{
        return !rows(c,"SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='internova_rdv'").isEmpty();
    }
    static Row owner(Connection c,String email)throws SQLException{
        var list=rows(c,"SELECT e.* FROM entreprises e JOIN utilisateurs u ON u.id=e.utilisateur_id WHERE u.email=? AND u.actif=1 AND u.role='ENTREPRISE'",email);
        if(list.size()!=1)throw new SQLException("Profil entreprise absent");
        return list.getFirst();
    }
    static State read(Connection c,String email)throws SQLException{
        var f=owner(c,email);boolean has=agenda(c);
        for(var pair:rows(c,"SELECT cle,valeur FROM internova_entreprise_champs WHERE entreprise_id=?",f.s("id")))f.put("extra."+pair.s("cle"),pair.s("valeur"));
        if(!rows(c,"SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='internova_pieces_entreprise'").isEmpty()){
            var pending=rows(c,"SELECT COUNT(*) AS n FROM affectations af JOIN candidatures ca ON ca.id=af.candidature_id JOIN offres o ON o.id=ca.offre_id WHERE o.entreprise_id=? AND af.statut IN ('CONFIRMEE','EN_COURS') AND NOT EXISTS (SELECT 1 FROM internova_pieces_entreprise p WHERE p.affectation_id=af.id AND p.entreprise_id=o.entreprise_id AND p.nature='Convention de stage')",f.s("id"));
            f.put("pendingAgreements",pending.getFirst().s("n"));
        }
        var offers=rows(c,"SELECT * FROM offres WHERE entreprise_id=? ORDER BY date_limite,id DESC",f.s("id"));
        var skills=new HashMap<String,StringJoiner>();
        for(var skill:rows(c,"SELECT o.id,k.nom FROM offres o JOIN offre_competences oc ON oc.offre_id=o.id JOIN competences k ON k.id=oc.competence_id WHERE o.entreprise_id=? ORDER BY k.nom",f.s("id")))
            skills.computeIfAbsent(skill.s("id"),i->new StringJoiner(", ")).add(skill.s("nom"));
        for(var offer:offers)offer.put("skills",Objects.toString(skills.get(offer.s("id")),""));
        var notes=rows(c,"SELECT id,titre,message,lue+0 AS lu,date_creation FROM notifications WHERE utilisateur_id=? ORDER BY date_creation DESC",f.s("utilisateur_id"));
        return new State(f,offers,
            rows(c,"SELECT a.*,o.titre,o.date_debut,o.date_fin,af.id affectation_id,af.statut affectation,(SELECT GROUP_CONCAT(k.nom ORDER BY k.nom SEPARATOR ' · ') FROM etudiant_competences ec JOIN competences k ON k.id=ec.competence_id WHERE ec.etudiant_id=s.id) competences,s.nom,s.prenom,s.ecole,s.filiere,s.ville,s.niveau,s.photo,s.utilisateur_id"+
            (has?",DATE_FORMAT(r.debut,'%Y-%m-%dT%H:%i') AS rdv,r.lieu":"")+
            " FROM candidatures a JOIN offres o ON a.offre_id=o.id JOIN etudiants s ON s.id=a.etudiant_id LEFT JOIN affectations af ON af.candidature_id=a.id "+
            (has?"LEFT JOIN internova_rdv r ON r.candidature_id=a.id ":"")+
            "WHERE o.entreprise_id=? ORDER BY a.date_candidature DESC",f.s("id")),has,notes);
    }
    private String email;
    State data;
    private boolean closed;
    final BorderPane root=new BorderPane();
    final VBox body=new VBox(15),menu=new VBox(9);
    final ScrollPane scroll=new ScrollPane(body);
    final Label message=new Label();
    final String[] pages={"Tableau de bord","Mes offres","Candidatures reçues","Entretiens","Profil entreprise"};
    int page;
    private Runnable exit;
    private static final String WINE="#653c24";
    BorderPane open(String mail,Runnable logout){
        setup(mail,logout);refresh(0,null);return root;
    }
    void setup(String mail,Runnable logout){
        email=mail;exit=logout;
        root.getStylesheets().add(getClass().getResource("/css/recrutement.css").toExternalForm());
        root.getStyleClass().add("company");
        scroll.setFitToWidth(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        body.getStyleClass().add("paper");menu.getStyleClass().add("side");
        root.setTop(menu);root.setCenter(layers);
        root.widthProperty().addListener((obs,a,b)->{boolean mini=b.doubleValue()<910;if(mini!=compact){compact=mini;navigation();}});
        navigation();
    }
    boolean compact;
    String initials(String name){
        return Arrays.stream(name.strip().split("\\s+")).filter(x->!x.isEmpty()).limit(2).map(x->x.substring(0,1)).collect(java.util.stream.Collectors.joining()).toUpperCase(Locale.FRENCH);
    }
    boolean atlasSafe(String firm){return firm.equalsIgnoreCase("Atlas Digital");}
    Region companyLogo(String file,String name,int size,boolean round){
        Node art;
        if(file.isBlank()&&atlasSafe(name)){
            var image=new javafx.scene.image.ImageView(images.computeIfAbsent("atlas-logo",k->new javafx.scene.image.Image(getClass().getResource("/images/entreprise/Logo_AD.png").toExternalForm())));
            image.setViewport(new javafx.geometry.Rectangle2D(4,5,125,125));
            image.setFitWidth(size-4);image.setFitHeight(size-4);art=image;
        }else art=avatar(file,name,size-4);
        var clip=new Rectangle(size-4,size-4);
        clip.setArcWidth(round?size:20);clip.setArcHeight(round?size:20);art.setClip(clip);
        var frame=new StackPane(art);frame.setMinSize(size,size);frame.setMaxSize(size,size);frame.setPrefSize(size,size);
        frame.setStyle("-fx-background-radius:"+(round?size:12)+";-fx-background-color:#fff9ed;");
        return frame;
    }
    Region photoMark(){return companyLogo(data.firm.s("logo"),data.firm.s("raison_sociale"),36,true);}
    Region divider(){var d=new Region();d.setMinSize(1,36);d.setMaxSize(1,36);d.setStyle("-fx-background-color:#d7c4ac;");return d;}
    void chooseArt(java.util.function.Consumer<String> savePath){
        var chooser=new javafx.stage.FileChooser();
        chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Images","*.jpg","*.png","*.jpeg","*.JPG","*.PNG","*.JPEG"));
        var file=chooser.showOpenDialog(root.getScene().getWindow());
        if(file==null)return;
        if(file.length()>5000000||file.getAbsolutePath().length()>500||new javafx.scene.image.Image(file.toURI().toString(),60,60,true,true).isError()){alert("Choisissez une image PNG ou JPEG valide de moins de 5 Mo.");return;}
        savePath.accept(file.getAbsolutePath());
    }
    StackPane facade(String path){
        var panel=new StackPane();panel.setMinWidth(0);
        double ratio=section==2?.12:section==1?.14:.183;
        panel.prefHeightProperty().bind(panel.widthProperty().multiply(ratio));
        panel.setMinHeight(Region.USE_PREF_SIZE);panel.setMaxHeight(Region.USE_PREF_SIZE);
        panel.setStyle("-fx-background-color:#53301a;");
        javafx.scene.image.Image image=null;
        if(!path.isBlank()&&new java.io.File(path).isFile())image=new javafx.scene.image.Image(new java.io.File(path).toURI().toString(),2200,1200,true,true);
        if((image==null||image.isError())&&atlas())image=images.computeIfAbsent("atlas-cover",k->new javafx.scene.image.Image(getClass().getResource("/images/entreprise/AtlasCover.png").toExternalForm()));
        if(image!=null&&!image.isError()){
            var view=new javafx.scene.image.ImageView(image);view.setManaged(false);
            double w=image.getWidth(),h=image.getHeight(),vw=Math.min(w,h/ratio),vh=vw*ratio;
            view.setViewport(new javafx.geometry.Rectangle2D((w-vw)/2,(h-vh)/2,vw,vh));
            view.fitWidthProperty().bind(panel.widthProperty());view.fitHeightProperty().bind(panel.heightProperty());panel.getChildren().add(view);
        }
        VBox.setMargin(panel,new Insets(-18,-30,0,-30));return panel;
    }
    Button tab(String text,boolean selected,Runnable run){
        var b=action(text,false,run);b.getStyleClass().setAll("button",selected?"selectedTab":"plainTab");return b;
    }
    void navigation(){
        var brand=ink("Internova",24,"#fff8ef",true);
        brand.setWrapText(false);brand.setMinWidth(Region.USE_PREF_SIZE);brand.setStyle(brand.getStyle()+"-fx-font-family:Serif;-fx-font-style:italic;");
        var row=line(symbol("M1 5 H25 V22 H1 Z M8 5 V1 H18 V5 M1 11 H25 M11 10 V14 H15 V10","#efb51e"),brand,gap());row.setSpacing(6);menu.getChildren().setAll(row);
        String[] labels={"Accueil","Mes offres","Candidatures","Entretiens","Mon entreprise"};
        for(int i=0;i<5;i++){
            int k=i;
            var b=action(compact?List.of("Accueil","Offres","Dossiers","Agenda","Profil").get(i):labels[i],false,()->{if(data!=null)render(k);else refresh(k,null);});
            b.getStyleClass().setAll("button",(page==5?0:page)==i?"chosen":"nav");row.getChildren().add(b);
        }
        String firm=data==null?"":data.firm.s("raison_sociale");
        var profile=action(data==null?"Déconnexion":compact?"":firm,false,()->{if(data==null){closed=true;exit.run();}else accountMenu();});profile.setMaxWidth(230);
        var id=ink(initials(firm),13,"#fff9ef",true);id.setStyle(id.getStyle()+"-fx-padding:7;-fx-background-radius:25;-fx-background-color:#a56c41;");
        profile.setGraphic(data!=null&&(atlasSafe(firm)||!data.firm.s("logo").isBlank())?photoMark():id);
        profile.getStyleClass().setAll("button","nav");
        profile.setText(profile.getText()+"  ⌄");
        var bell=action("",false,()->{if(data!=null)notifications(extra("prefs.unread").equals("on"));});
        bell.setAccessibleText("Notifications");bell.getStyleClass().setAll("button","nav");
        var glyph=new StackPane(symbol("M2 17 Q4 15 4 10 Q4 3 10 3 Q16 3 16 10 Q16 15 18 17 Z M8 20 Q10 22 12 20 M10 3 V1","#efb51e"));
        if(data!=null&&!extra("prefs.dot").equals("off")&&(data.notes.stream().anyMatch(n->n.s("lu").equals("0"))||data.apps.stream().anyMatch(this::due))){
            var dot=new Circle(4,javafx.scene.paint.Color.GOLD);dot.setTranslateX(11);dot.setTranslateY(-11);glyph.getChildren().add(dot);
        }
        bell.setGraphic(glyph);
        for(var n:row.getChildren())if(n instanceof Button b)b.setStyle("-fx-padding:8 9;-fx-font-size:15px;");profile.setStyle("-fx-padding:7 4;-fx-font-size:15px;");row.getChildren().addAll(gap(),bell,ink("│",17,"#c4a887",false),profile);
        if(!message.visibleProperty().isBound())message.visibleProperty().bind(message.textProperty().isNotEmpty());
        if(!message.managedProperty().isBound())message.managedProperty().bind(message.visibleProperty());
        menu.getChildren().add(message);
    }
    SVGPath symbol(String path,String color){
        var p=new SVGPath();p.setContent(path);p.setStroke(javafx.scene.paint.Color.web(color));p.setFill(null);p.setStrokeWidth(1.55);return p;
    }
    private boolean schemaReady;
    private void prepareSchema(){
        Thread.startVirtualThread(()->{
            try(var c=DatabaseConnection.getConnection();
                var input=Objects.requireNonNull(getClass().getResourceAsStream("/entreprise.sql"));
                var statement=c.createStatement()){
                if(!"internova_db".equals(c.getCatalog()))throw new SQLException("Base inattendue");
                for(String sql:new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).split(";"))
                    if(!sql.isBlank())statement.execute(sql);
                Platform.runLater(()->{root.setDisable(false);if(!closed)refresh(0,null);});
            }catch(Exception ex){
                Platform.runLater(()->{root.setDisable(false);message.setText("Initialisation incomplète. Vérifiez le droit CREATE dans internova_db.");});
            }
        });
    }
    void refresh(int destination,Job job){
        if(closed||root.isDisabled())return;
        root.setDisable(true);message.setText("Synchronisation…");
        Thread.startVirtualThread(()->{
            boolean committed=false;
            try(var c=DatabaseConnection.getConnection()){
                if(!schemaReady && rows(c,"SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('internova_entreprise_champs','internova_rdv','internova_pieces_entreprise')").size()!=3){
                    Platform.runLater(()->{
                        if(closed)return;
                        root.setDisable(false);message.setText("");
                        if(confirm("Ajouter les tables manquantes dans internova_db pour le profil, les rendez-vous et les documents ? Aucune donnée existante ne sera remplacée.")){
                            root.setDisable(true);message.setText("Initialisation…");prepareSchema();
                        }else exit.run();
                    });return;
                }
                if(job!=null){
                    c.setAutoCommit(false);
                    try{job.run(c,owner(c,email).s("id"));c.commit();committed=true;}
                    catch(Exception e){c.rollback();throw e;}
                    c.setAutoCommit(true);
                }
                State fresh=read(c,email);
                Platform.runLater(()->{if(closed)return;root.setDisable(false);schemaReady=true;data=fresh;render(destination);message.setText(job==null?"":"✓  Enregistré");});
            }catch(Exception e){
                e.printStackTrace();
                String text=committed?"Enregistré. Actualisez les données.":e instanceof IllegalArgumentException?e.getMessage():"Vérifiez MySQL, les droits et la console Eclipse. Actualisez avant de réessayer.";
                Platform.runLater(()->{root.setDisable(false);message.setText("");if(!closed)alert(text);});
            }
        });
    }
    void alert(String s){var a=new Alert(Alert.AlertType.INFORMATION,s,ButtonType.OK);a.initOwner(root.getScene().getWindow());a.setHeaderText("Internova");a.showAndWait();}
    boolean confirm(String s){var a=new Alert(Alert.AlertType.CONFIRMATION,s,ButtonType.CANCEL,ButtonType.OK);a.initOwner(root.getScene().getWindow());a.setHeaderText("Confirmer cette action ?");return a.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK;}
    Label ink(String s,int size,String color,boolean bold){
        var l=new Label(s);l.setWrapText(true);l.setMinWidth(0);l.setStyle("-fx-text-fill:"+color+";-fx-font-size:"+size+"px;"+(bold?"-fx-font-weight:bold;":""));return l;
    }
    Label title(String s){var l=ink(s,20,"#442412",true);l.setStyle(l.getStyle()+"-fx-font-family:Serif;");return l;}
    HBox line(Node... nodes){var h=new HBox(10,nodes);h.setAlignment(Pos.CENTER_LEFT);return h;}
    Region gap(){var g=new Region();HBox.setHgrow(g,Priority.ALWAYS);return g;}
    VBox card(Node... nodes){var v=new VBox(8,nodes);v.getStyleClass().add("sheet");return v;}
    FlowPane flow(Node... nodes){var f=new FlowPane(8,8,nodes);f.setPrefWrapLength(250);f.setAlignment(Pos.CENTER_LEFT);return f;}
    Button action(String text,boolean primary,Runnable r){var b=new Button(text);b.getStyleClass().add(primary?"solid":"light");b.setOnAction(e->r.run());return b;}
    String status(String s){return switch(s){
        case "DEPOSEE"->"Déposée";case "PRESELECTIONNEE"->"Présélectionnée";case "ENTRETIEN"->"Entretien";case "ACCEPTEE"->"Acceptée";case "REFUSEE"->"Refusée";case "RETIREE"->"Retirée";
        case "VALIDEE"->"Validée";case "CLOTUREE"->"Clôturée";default->"En attente";};}
    Label badge(Row r){
        String s=r.s("statut");boolean ok=Set.of("VALIDEE","ACCEPTEE","ENTRETIEN").contains(s);
        var l=ink(status(s),12,ok?"#505e33":"#823d28",true);l.setStyle(l.getStyle()+"-fx-background-radius:18;-fx-padding:5 11;-fx-background-color:"+(ok?"#e6ebd9":"#fbe9d9")+";");return l;
    }
    static final DateTimeFormatter DAY=DateTimeFormatter.ofPattern("d MMM yyyy",Locale.FRENCH);
    String date(String s){return s.length()<10?"—":LocalDate.parse(s.substring(0,10)).format(DAY);}
    String name(Row r){return r.s("prenom")+" "+r.s("nom");}
    static final ZoneId MOROCCO=ZoneId.of("Africa/Casablanca");
    LocalDate today(){return LocalDate.now(MOROCCO);}
    void render(int k){
        page=k;navigation();scroll.setVvalue(0);message.setText("");message.setStyle("-fx-text-fill:#fff6df;");
        dismiss();body.getChildren().clear();
        switch(k){case 0->home();case 1->catalog(false);case 2->catalog(true);case 3->meetings();case 4->profile();case 5->trainees();}
    }
    Label big(String s){var l=ink(s,27,"#402315",true);l.setStyle(l.getStyle()+"-fx-font-family:Serif;");return l;}
    long count(String s){return data.apps.stream().filter(r->s.equals(r.s("statut"))).count();}
    boolean active(Row o){return "VALIDEE".equals(o.s("statut"))&&o.s("date_limite").compareTo(today().toString())>=0;}
    long volume(Row o){return data.apps.stream().filter(a->a.s("offre_id").equals(o.s("id"))).count();}
    List<Row> scheduled(){return data.apps.stream().filter(a->"ENTRETIEN".equals(a.s("statut"))&&a.s("rdv").length()>=16).sorted(Comparator.comparing(a->a.s("rdv"))).toList();}
    Button link(String text,Runnable r){var b=action(text,false,r);b.getStyleClass().setAll("button","textLink");b.setStyle("-fx-background-color:transparent;-fx-font-size:15;-fx-padding:2;-fx-text-fill:#63351e;");return b;}
    private javafx.beans.binding.DoubleBinding homeSize(double base,double rate,double limit){
        return javafx.beans.binding.Bindings.createDoubleBinding(
            ()->base+Math.clamp(scroll.getHeight()-735,0,limit)*rate,scroll.heightProperty());
    }
    Region graph(List<Row> rows,String field,int days,boolean small){
        var pane=new Pane();pane.setMinWidth(0);pane.setPrefSize(small?62:300,small?35:102);if(!small)pane.prefHeightProperty().bind(homeSize(102,.29,280));
        var c=new javafx.scene.canvas.Canvas();c.setManaged(false);pane.getChildren().add(c);
        Runnable draw=()->{
            double w=pane.getWidth(),h=pane.getHeight();if(w<42||h<20)return;
            c.setWidth(w);c.setHeight(h);var g=c.getGraphicsContext2D();g.clearRect(0,0,w,h);
            int n=small?7:Math.min(7,days);int[] points=new int[n];
            var start=today().minusDays(days-1);
            for(Row r:rows){String dt=r.s(field);if(dt.length()<10)continue;
                int diff=(int)(LocalDate.parse(dt.substring(0,10)).toEpochDay()-start.toEpochDay());
                if(diff<0||diff>=days)continue;
                for(int j=0;j<n;j++)if(diff<=((days-1)*j)/(n-1))points[j]++;
            }
            double x0=small?3:32,y0=h-(small?4:24),dx=(w-x0-(small?3:28))/(n-1),dy=(y0-(small?4:18))/Math.max(1,points[n-1]);
            var brown=javafx.scene.paint.Color.web("#bc8015");g.setFill(brown);g.setFont(javafx.scene.text.Font.font(11));
            if(!small){
                g.setStroke(javafx.scene.paint.Color.web("#e8dbcc"));g.setTextAlign(javafx.scene.text.TextAlignment.CENTER);
                for(int j=0;j<n;j++){
                    var dt=start.plusDays(((days-1)*j)/(n-1));double x=x0+dx*j;
                    if(w>375||j%2==0)g.fillText(dt.format(DateTimeFormatter.ofPattern("dd/MM")),x,h-5);
                }
                int step=Math.max(1,(points[n-1]+3)/4);
                for(int i=0;i<=points[n-1];i+=step){g.strokeLine(x0,y0-i*dy,w-15,y0-i*dy);g.fillText(""+i,13,y0-i*dy+3);}
            }
            g.beginPath();g.moveTo(x0,y0);for(int i=0;i<n;i++)g.lineTo(x0+i*dx,y0-points[i]*dy);
            g.lineTo(x0+(n-1)*dx,y0);g.closePath();g.setFill(javafx.scene.paint.Color.web("#d7ae835c"));g.fill();
            g.setLineWidth(1.8);g.setStroke(brown);g.setFill(javafx.scene.paint.Color.WHITE);
            for(int i=0;i<n;i++){double x=x0+i*dx,y=y0-points[i]*dy;if(i>0)g.strokeLine(x-dx,y0-points[i-1]*dy,x,y);g.fillOval(x-2,y-2,4,4);g.strokeOval(x-2,y-2,4,4);}
        };
        pane.widthProperty().addListener(o->draw.run());pane.heightProperty().addListener(o->draw.run());return pane;
    }
    static Set<String> skillsOf(String raw){
        Set<String> result=new LinkedHashSet<>();
        if(raw!=null)for(String part:raw.split("[,;·]"))if(!part.isBlank())result.add(part.strip().toLowerCase(Locale.ROOT));
        return result;
    }
    static int score(String need,String have){
        var expected=skillsOf(need);int n=expected.size();if(n==0)return -1;
        expected.retainAll(skillsOf(have));return (int)Math.round(100.0*expected.size()/n);
    }
    VBox matching(Row a){
        String need=data.offers.stream().filter(o->o.s("id").equals(a.s("offre_id"))).findFirst().map(o->o.s("skills")).orElse("");
        String have=a.s("competences");int value=score(need,have);
        var tags=flow();var offered=skillsOf(have);
        for(String part:have.split("[,;·]"))if(!part.isBlank())tags.getChildren().add(legend(part.strip(),"#e3e9ca"));
        for(String part:need.split("[,;·]"))if(!part.isBlank()&&!offered.contains(part.strip().toLowerCase(Locale.ROOT)))tags.getChildren().add(legend(part.strip()+" · non déclarée","#fae0c8"));
        var result=new VBox(8,line(title("Compétences"),gap(),ink(value<0?"Critères non précisés":value+" % de correspondance",14,"#60672e",true)),tags);
        if(value>=0){var bar=new ProgressBar(value/100.0);bar.setMaxWidth(Double.MAX_VALUE);result.getChildren().add(bar);}
        return result;
    }
    Label heading(String text){
        var l=ink(text,34,WINE,false);l.setStyle(l.getStyle()+"-fx-font-family:Serif;-fx-font-style:italic;");return l;
    }
    void exportStats(String output){
        var chooser=new javafx.stage.FileChooser();chooser.setInitialFileName("Recrutement-"+today()+".csv");
        var file=chooser.showSaveDialog(root.getScene().getWindow());if(file==null)return;
        Thread.startVirtualThread(()->{
            try{
                java.nio.file.Files.writeString(file.toPath(),output,java.nio.file.StandardOpenOption.CREATE_NEW);
                Platform.runLater(()->{if(!closed)alert("Export enregistré.");});
            }catch(java.io.IOException ex){Platform.runLater(()->{if(!closed)alert("Choisissez un nouveau nom dans un dossier accessible.");});}
        });
    }
    Region measure(long amount,long max,int width,String color){
        var track=new Pane();track.setMinSize(12,7);track.setPrefSize(width,7);track.setMaxSize(width,7);
        var fill=new Rectangle();fill.setHeight(7);fill.setArcHeight(4);fill.setArcWidth(4);
        fill.widthProperty().bind(track.widthProperty().multiply(amount/(double)Math.max(1,max)));
        fill.setFill(javafx.scene.paint.Color.web(color));track.getChildren().add(fill);
        track.setStyle("-fx-background-color:#f0e4d1;-fx-background-radius:3;");return track;
    }
    Button priority(String text,Runnable onClick){
        var b=action("",false,onClick);b.getStyleClass().setAll("button","agendaLink");
        var content=line(ink(text,15,"#fff8ed",false),gap(),ink("→",19,"#e4ae3d",true));
        content.prefWidthProperty().bind(b.widthProperty().subtract(5));content.setMinWidth(0);
        b.setGraphic(content);b.setAccessibleText(text);b.setMaxWidth(Double.MAX_VALUE);b.setMinWidth(0);
        b.setStyle("-fx-padding:3 0;");return b;
    }
    void home(){
        var export=new StringBuilder("\ufeffOffre de stage;Candidatures;Entretiens;Retenus\r\n");
        var totals=new HashMap<String,Long>();
        for(var app:data.apps)totals.merge(app.s("offre_id"),1L,Long::sum);
        var active=data.offers.stream().filter(this::active).sorted(Comparator.comparingLong((Row o)->totals.getOrDefault(o.s("id"),0L)).reversed()).toList();
        var main=new VBox(5,ink(data.firm.s("raison_sociale").toUpperCase(Locale.FRENCH)+"    /    "+today().format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.FRENCH)).toUpperCase(Locale.FRENCH),16,"#a86d08",true),
            line(big("Suivi du recrutement"),gap(),link("↻  Mis à jour à "+LocalTime.now(MOROCCO).format(DateTimeFormatter.ofPattern("HH:mm")),()->refresh(0,null)),action("↓  Exporter",false,()->exportStats(export.toString())),action("+  Créer une offre",true,()->{render(1);edit(new Row());})),
            line(symbol("M1 5 H23 V20 H1 Z M8 5 V1 H16 V5 M1 11 H23","#b07b16"),title(active.size()+" offres actives"),gap(),link("Voir les offres ↗",()->render(1))));
        var toolbar=(HBox)main.getChildren().get(1);
        for(var node:toolbar.getChildren())if(node instanceof Button b)b.setStyle("-fx-padding:6 8;-fx-font-size:13px;");
        var headline=(Label)toolbar.getChildren().getFirst();
        headline.setWrapText(false);headline.setStyle(headline.getStyle()+(root.getWidth()>=1250?"-fx-font-size:31px;":"-fx-font-size:25px;"));
        var table=new GridPane();table.setVgap(0);table.setHgap(0);
        for(int pct:new int[]{37,30,17,16}){var column=new ColumnConstraints();column.setPercentWidth(pct);table.getColumnConstraints().add(column);}
        table.addRow(0,new Label("OFFRE DE STAGE"),new Label("CANDIDATURES"),new Label("ENTRETIENS"),new Label("RETENUS"));
        int i=1;long all=0,met=0,hired=0,other=0,otherMet=0,otherHired=0;long peak=active.isEmpty()?1:volume(active.getFirst());
        for(var offer:active){
            var apps=data.apps.stream().filter(a->a.s("offre_id").equals(offer.s("id"))).toList();
            long interviews=apps.stream().filter(a->!a.s("rdv").isEmpty()||a.s("statut").equals("ENTRETIEN")).count();
            long ok=apps.stream().filter(a->a.s("statut").equals("ACCEPTEE")).count();
            all+=apps.size();met+=interviews;hired+=ok;
            String title=offer.s("titre").strip().replace("\r"," ").replace("\n"," ");
            if(!title.isBlank()&&"@=+-".indexOf(title.charAt(0))>=0)title="'"+title;
            export.append('"').append(title.replace("\"","\"\"")).append("\";").append(apps.size()).append(';').append(interviews).append(';').append(ok).append("\r\n");
            if(i>4){other+=apps.size();otherMet+=interviews;otherHired+=ok;continue;}
            var job=link(offer.s("titre"),()->{render(2);offerFilter.setValue(offer.s("titre"));});
            job.setMinWidth(0);job.setStyle("-fx-font-weight:bold;-fx-padding:0;-fx-font-size:15px;");
            var label=line(job);
            long days=LocalDate.parse(offer.s("date_limite")).toEpochDay()-today().toEpochDay();
            if(days<=2){var dueTag=legend("J−"+days,"#fae7c2");dueTag.setStyle(dueTag.getStyle()+"-fx-padding:2 7;");label.getChildren().add(dueTag);}
            table.addRow(i++,label,line(new Label(""+apps.size()),measure(apps.size(),peak,135,"#b67e10")),new Label(""+interviews),new Label(""+ok));
        }
        if(active.size()>4)table.addRow(i++,link((active.size()-4)+" autre"+(active.size()==5?" offre":"s offres"),()->render(1)),line(new Label(""+other),measure(other,Math.max(peak,other),135,"#b67e10")),new Label(""+otherMet),new Label(""+otherHired));
        table.addRow(i,title("Total"),title(""+all),title(""+met),title(""+hired));
        if(data.apps.size()!=all){
            var scope=ink("Graphiques sur toutes les offres",12,WINE,false);
            ((HBox)main.getChildren().get(2)).getChildren().add(2,scope);scope.setWrapText(false);scope.setMinWidth(0);
        }
        for(Node cell:table.getChildren())if(cell instanceof Region r){
            int row=GridPane.getRowIndex(cell);
            r.setMaxWidth(Double.MAX_VALUE);r.setMinHeight(24);r.prefHeightProperty().bind(homeSize(27,.065,280));
            r.setStyle(r.getStyle()+";-fx-border-color:transparent transparent #e6d8ca transparent;-fx-padding:2 9;-fx-alignment:center-left;"+(row==0?"-fx-font-size:12px;-fx-font-weight:bold;":row==i?"-fx-background-color:#f1e6d7;-fx-font-size:17px;":"-fx-font-size:15px;"));
        }
        main.getChildren().addAll(new Separator(),table);
        var period=new ComboBox<String>();period.getItems().addAll("7 jours","14 jours","30 jours","3 mois","12 mois");period.setValue("7 jours");
        var plot=card(line(title("Évolution"),gap(),period),graph(data.apps,"date_candidature",7,false));
        period.setOnAction(e->plot.getChildren().set(1,graph(data.apps,"date_candidature",List.of(7,14,30,90,365).get(period.getSelectionModel().getSelectedIndex()),false)));
        var ring=new StackPane();ring.setMinSize(96,96);ring.setMaxSize(96,96);
        var sectors=new LinkedHashMap<String,Integer>();
        for(var a:data.apps){String s=data.offers.stream().filter(o->o.s("id").equals(a.s("offre_id"))).map(o->o.s("secteur")).findFirst().orElse("");sectors.merge(s.isBlank()?"Autres":s,1,Integer::sum);}
        var legend=new VBox(3);legend.spacingProperty().bind(homeSize(3,.045,250));HBox.setHgrow(legend,Priority.ALWAYS);double angle=90;int idx=0,left=data.apps.size();
        var palette=List.of("#502a14","#ab6c19","#daa539","#ecd6ac");
        var sorted=sectors.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).toList();
        for(var entry:sorted){
            boolean rest=idx==3&&sorted.size()>4;int num=rest?left:entry.getValue();left-=num;
            String color=palette.get(idx++);double len=360.0*num/data.apps.size();
            var arc=new Arc(48,48,37,37,angle,-len);arc.setManaged(false);arc.setFill(null);arc.setStrokeWidth(20);arc.setStroke(javafx.scene.paint.Color.web(color));ring.getChildren().add(arc);angle-=len;
            var sectorLabel=ink("●  "+(rest?"Autres":entry.getKey()),root.getWidth()>=1250?14:12,idx>=3?"#885717":color,true);legend.getChildren().add(line(sectorLabel,gap(),ink(""+num,12,WINE,true)));if(rest)break;
        }
        ring.getChildren().add(big(""+data.apps.size()));
        if(data.apps.isEmpty())legend.getChildren().add(ink("Aucune candidature reçue.",13,WINE,false));
        var distribution=card(title("Répartition"),line(ring,legend));
        var recent=card(line(symbol("M1 21 Q1 13 10 13 Q19 13 19 21 M6 6 A4 4 0 1 0 14 6 A4 4 0 1 0 6 6 M17 3 Q23 7 17 11 M20 14 Q25 15 25 21","#b07b16"),title("Dernières candidatures"),gap(),link("Tout voir  →",()->render(2))));
        for(var a:data.apps.stream().limit(2).toList()){
            var who=link(name(a),()->dossier(a));who.setStyle("-fx-alignment:center-left;-fx-font-weight:bold;");who.setPrefWidth(170);who.setMinWidth(0);
            var job=ink("•    "+a.s("titre"),14,WINE,true);job.setWrapText(false);job.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(job,Priority.ALWAYS);
            var row=line(avatar(a.s("photo"),name(a),32),who,job,ink(date(a.s("date_candidature")),14,WINE,false),badge(a));
            row.setStyle("-fx-border-color:#dfc49e transparent transparent transparent;-fx-padding:4 10;");
            row.prefHeightProperty().bind(homeSize(42,.07,250));recent.getChildren().add(row);
        }
        recent.setSpacing(1);
        if(data.apps.isEmpty())recent.getChildren().add(new Label("Aucun dossier à examiner."));
        var funnel=new VBox(4,title("Parcours"));funnel.spacingProperty().bind(homeSize(4,.053,250));
        long received=data.apps.size(),accepted=count("ACCEPTEE"),interviewed=data.apps.stream().filter(a->!a.s("rdv").isEmpty()||a.s("statut").equals("ENTRETIEN")).count();
        long[] counts={received,count("ENTRETIEN")+accepted+count("PRESELECTIONNEE"),interviewed,accepted};
        String[] steps={"Reçues","Présélections","Entretiens","Retenues"};
        for(int j=0;j<4;j++){
            var meter=measure(counts[j],received,105,palette.get(j));HBox.setHgrow(meter,Priority.ALWAYS);
            var tag=ink(steps[j],root.getWidth()>=1250?14:12,WINE,false);tag.setPrefWidth(88);tag.setMinWidth(Region.USE_PREF_SIZE);tag.setWrapText(false);
            var number=ink(""+counts[j],13,WINE,true);number.setMinWidth(Region.USE_PREF_SIZE);var entry=line(tag,meter,number);entry.setSpacing(4);funnel.getChildren().add(entry);
        }
        funnel.getChildren().add(ink(Math.round(100.0*accepted/Math.max(1,received))+" % de candidatures retenues",14,WINE,false));
        for(var block:List.of(plot,distribution,recent))block.getStyleClass().clear();
        for(var block:List.of(distribution,funnel))block.setStyle("-fx-padding:0 0 0 14;-fx-border-width:0 0 0 1;-fx-border-color:#ddc8ac;");
        var charts=new GridPane();charts.setHgap(12);
        for(int percent:new int[]{36,36,28}){var cc=new ColumnConstraints();cc.setPercentWidth(percent);charts.getColumnConstraints().add(cc);}
        charts.addRow(0,plot,distribution,funnel);
        main.getChildren().addAll(root.getWidth()<1000?new VBox(10,Atelier.columns(List.of(plot,distribution),51,730),funnel):charts,new Separator(),recent);
        long due=active.stream().filter(o->o.s("date_limite").compareTo(today().plusDays(2).toString())<=0).count();
        long future=scheduled().stream().filter(a->!LocalDateTime.parse(a.s("rdv")).isBefore(LocalDateTime.now(MOROCCO))).count();
        String pending=data.firm.getOrDefault("pendingAgreements","0");
        var alerts=new VBox(1,ink("Alertes et priorités",24,"white",false),
            priority(count("DEPOSEE")+" dossiers sans réponse",this::pending),
            priority(due+(due==1?" offre expire":" offres expirent")+" sous 2 jours",()->render(1)),
            priority(future+(future==1?" entretien à venir":" entretiens à venir"),()->render(3)),
            priority(pending+(pending.equals("1")?" convention en attente":" conventions en attente"),()->render(5)));
        alerts.setPadding(new Insets(6,22,0,22));
        alerts.spacingProperty().bind(homeSize(4,.08,190));
        var banner=photo("Bureau",(int)Math.clamp(root.getWidth()*.148,140,270));
        var rule=new Region();rule.setStyle("-fx-background-color:#b98c3f;");rule.setMaxHeight(1);rule.setPrefHeight(1);HBox.setHgrow(rule,Priority.ALWAYS);
        var caption=line(ink("AGENDA",15,"#edbc42",true),rule);caption.setPadding(new Insets(3,22,0,22));
        String stamp=today().format(DateTimeFormatter.ofPattern("EEEE d MMMM",Locale.FRENCH));
        var day=ink(stamp.substring(0,1).toUpperCase(Locale.FRENCH)+stamp.substring(1),25,"white",false);
        day.setPadding(new Insets(0,22,0,22));
        var side=new VBox(6,banner,caption,day,agenda(true),alerts);side.spacingProperty().bind(homeSize(6,.05,170));
        side.setStyle("-fx-background-color:linear-gradient(to bottom right,#482918,#351d10);");
        var ornament=new Pane();ornament.setPrefSize(101,86);ornament.setMinHeight(0);ornament.setMaxSize(101,86);
        for(int j=0;j<=8;j++){
            double angleRad=j*Math.PI/16;
            var ray=new Line(95,81,95-73*Math.cos(angleRad),81-73*Math.sin(angleRad));
            ray.setStroke(javafx.scene.paint.Color.web("#bc8a29"));ornament.getChildren().add(ray);
        }
        var arc=new Arc(95,81,73,73,90,90);arc.setStroke(javafx.scene.paint.Color.web("#bc8a29"));arc.setFill(null);ornament.getChildren().add(arc);
        var footer=line(gap(),ornament);footer.setPrefHeight(8);footer.setMinHeight(0);footer.setAlignment(Pos.BOTTOM_RIGHT);VBox.setVgrow(footer,Priority.ALWAYS);
        side.getChildren().add(footer);
        var layout=Atelier.columns(List.of(main,side),69,960);
        main.spacingProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(()->Math.clamp((scroll.getHeight()-610)/9,2,16),scroll.heightProperty()));
        recent.spacingProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(()->Math.clamp((scroll.getHeight()-620)/14,1,10),scroll.heightProperty()));
        
        side.minHeightProperty().bind(javafx.beans.binding.Bindings.when(scroll.widthProperty().greaterThan(1000)).then(scroll.heightProperty().subtract(2)).otherwise(0));
        VBox.setMargin(layout,new Insets(-18,-30,-18,0));main.setPadding(new Insets(12,10,6,6));body.getChildren().add(layout);
    }
    private final Map<String,javafx.scene.image.Image> images=new HashMap<>();
    Region picture(String file,int x,int y,int w,int h,int height){
        var img=images.computeIfAbsent(file,key->new javafx.scene.image.Image(getClass().getResource("/images/"+key+".png").toExternalForm()));
        var view=new javafx.scene.image.ImageView(img);view.setManaged(false);
        var p=new Pane(view);p.setMinHeight(height);p.setPrefHeight(height);p.setMaxHeight(height);p.setMinWidth(0);
        var mask=new Rectangle();mask.setArcWidth(12);mask.setArcHeight(12);mask.widthProperty().bind(p.widthProperty());mask.heightProperty().bind(p.heightProperty());p.setClip(mask);
        view.fitWidthProperty().bind(p.widthProperty());view.fitHeightProperty().bind(p.heightProperty());
        p.widthProperty().addListener((o,a,b)->{if(file.equals("entreprise/Bureau")){
                int needed=(int)Math.max(1,Math.round(b.doubleValue()*h/w));
                p.setMinHeight(needed);p.setPrefHeight(needed);p.setMaxHeight(needed);return;
            }
            double ratio=Math.max(1,b.doubleValue())/height;
            double vw=Math.min(w,h*ratio),vh=Math.min(h,w/ratio);view.setViewport(new javafx.geometry.Rectangle2D(x+(w-vw)/2,y+(h-vh)/2,vw,vh));});
        return p;
    }
    StackPane avatar(String file,String name,int size){
        var l=ink(initials(name),Math.max(12,size/3),"#fff4de",true);l.setStyle(l.getStyle()+"-fx-font-family:Serif;-fx-font-style:italic;");
        var p=new StackPane(l);p.setClip(new Circle(size/2.0,size/2.0,size/2.0));p.setStyle("-fx-background-color:linear-gradient(to bottom right,#7b4b2b,#36190e);-fx-background-radius:10;");p.setMinSize(size,size);p.setMaxSize(size,size);
        if(!file.isBlank())try{
            var f=new java.io.File(file);
            if(f.isFile()&&f.length()<6000000&&file.toLowerCase(Locale.ROOT).matches(".*[.](png|jpe?g)")){
                var img=new javafx.scene.image.Image(f.toURI().toString(),size*2,size*2,true,true);
                if(!img.isError()){var v=new javafx.scene.image.ImageView(img);double w=img.getWidth(),h=img.getHeight(),d=Math.min(w,h);v.setViewport(new javafx.geometry.Rectangle2D((w-d)/2,(h-d)/2,d,d));v.setFitWidth(size);v.setFitHeight(size);var clip=new Rectangle(size,size);clip.setArcWidth(18);clip.setArcHeight(18);v.setClip(clip);p.getChildren().setAll(v);}
            }
        }catch(RuntimeException ignored){}
        return p;
    }
    ComboBox<String> filter(String all,List<Row> rows,String field){
        var c=new ComboBox<String>();c.getItems().add(all);rows.stream().map(r->r.s(field)).filter(s->!s.isBlank()).distinct().sorted().forEach(c.getItems()::add);
        c.setValue(all);c.setMaxWidth(175);return c;
    }
    boolean matches(ComboBox<String> c,String s){return c.getSelectionModel().getSelectedIndex()<=0||c.getValue().equals(s);}
    String offerState(Row o){return active(o)?"Active":o.s("statut").equals("VALIDEE")?"Expirée":status(o.s("statut"));}
    void catalog(boolean apps){
        if(apps){applications();return;}
        var search=new TextField();search.setPromptText("Rechercher une offre…");search.setPrefWidth(265);
        var city=filter("Ville",data.offers,"ville");var type=filter("Type",data.offers,"type_stage");
        var state=new ComboBox<String>();state.getItems().add("Statut");data.offers.stream().map(this::offerState).distinct().forEach(state.getItems()::add);if(!state.getItems().contains("Active"))state.getItems().add("Active");
        state.setValue("Active");
        long n=data.offers.stream().filter(this::active).count();
        body.getChildren().add(line(heading("Mes offres de stage"),gap(),action("+  Créer une offre",true,()->edit(new Row()))));
        var sort=new ComboBox<String>();sort.getItems().addAll("Trier par échéance","Titre","Candidatures");sort.setValue("Trier par échéance");
        var tiles=action("",!registry,()->{registry=false;render(1);});var rowsView=action("",registry,()->{registry=true;render(1);});
        tiles.setTooltip(new Tooltip("Grille"));tiles.setAccessibleText("Grille");rowsView.setTooltip(new Tooltip("Liste"));rowsView.setAccessibleText("Liste");
        tiles.setGraphic(symbol("M1 1 H8 V8 H1 Z M12 1 H19 V8 H12 Z M1 12 H8 V19 H1 Z M12 12 H19 V19 H12 Z",registry?WINE:"white"));
        rowsView.setGraphic(symbol("M1 3 H4 M7 3 H20 M1 10 H4 M7 10 H20 M1 17 H4 M7 17 H20",registry?"white":WINE));
        city.setPrefWidth(155);type.setPrefWidth(145);sort.setPrefWidth(232);
        var otherStates=new MenuButton("•••");
        otherStates.setAccessibleText("Autres statuts");
        for(String value:List.of("En attente","Expirée","Statut")){
            var item=new MenuItem(value.equals("Statut")?"Toutes les offres":value);
            item.setOnAction(e->state.setValue(value));otherStates.getItems().add(item);
        }
        var bar=flow(search,city,type,sort,line(tiles,rowsView),otherStates);
        var list=new VBox(5);
        int[] pageNo={0};var footer=line();var shelf=new VBox(10);
        for(String key:new TreeSet<>(data.firm.keySet()))if(key.startsWith("extra.draft.")&&key.endsWith(".titre")){
            var draft=new Row();String prefix=key.substring(6,key.length()-5);
            for(String field:offerFields)draft.put(field,extra(prefix+field));
            draft.put("draft",prefix);
            shelf.getChildren().add(line(title(draft.s("titre")),gap(),action("Reprendre",false,()->edit(draft)),action("Supprimer",false,()->{
                if(confirm("Supprimer ce brouillon ?"))refresh(1,(c,id)->deleteDraft(c,id,prefix));
            })));
        }
        if(shelf.getChildren().isEmpty())shelf.getChildren().add(new Label("Aucun brouillon."));
        var statusTabs=flow(tab("Actives  "+n,true,()->state.setValue("Active")),tab("Brouillons  "+data.firm.keySet().stream().filter(k->k.startsWith("extra.draft.")&&k.endsWith(".titre")).count(),false,()->body.getChildren().setAll(line(big("Brouillons"),gap(),action("Retour",false,()->render(1))),shelf)),tab("Clôturées  "+data.offers.stream().filter(o->offerState(o).equals("Clôturée")).count(),false,()->state.setValue("Clôturée")));
        body.getChildren().add(statusTabs);
        state.valueProperty().addListener((obs,old,value)->{
            int chosen=List.of("Active","Brouillons","Clôturée").indexOf(value);
            otherStates.setText(chosen<0?(value.equals("Statut")?"Toutes":value):"•••");
            for(int i=0;i<3;i++)statusTabs.getChildren().get(i).getStyleClass().setAll("button",i==chosen?"selectedTab":"plainTab");
        });
        bar.setHgap(13);var host=new VBox();body.getChildren().addAll(bar,host,footer);
        Runnable[] go=new Runnable[1];Runnable redraw=()->{
            footer.getChildren().clear();int totalRows=0;list.getChildren().clear();if(registry){
                var header=line();String[] names={"OFFRE DE STAGE","VILLE   /   DURÉE   /   TYPE","CANDIDATURES","DATE LIMITE"};int[] widths={270,320,145,135};
                for(int j=0;j<names.length;j++){var label=ink(names[j],13,WINE,true);label.setPrefWidth(widths[j]);header.getChildren().add(label);}
                header.getChildren().addAll(gap(),ink("ACTIONS",13,WINE,true));header.setPadding(new Insets(10));list.getChildren().add(header);
            }var g=new GridPane();g.setHgap(14);g.setVgap(14);var cards=new ArrayList<VBox>();
            Comparator<Row> order=switch(sort.getSelectionModel().getSelectedIndex()){
                case 1->Comparator.comparing(o->o.s("titre"),String.CASE_INSENSITIVE_ORDER);
                case 2->Comparator.comparingLong(this::volume).reversed();
                default->Comparator.comparing(o->o.s("date_limite"));};
            for(var r:data.offers.stream().sorted(order).toList()){
                String t=r.s("titre");
                if(!matches(city,r.s("ville"))||!matches(type,r.s("type_stage"))||!("Statut".equals(state.getValue())||offerState(r).equals(state.getValue()))||!(t+" "+r.s("description")+" "+r.s("secteur")).toLowerCase(Locale.ROOT).contains(search.getText().strip().toLowerCase(Locale.ROOT)))continue;
                if(!registry&&totalRows++/6!=pageNo[0])continue;
                var image=illustration(t,(int)Math.clamp(root.getWidth()*.096,97,174));
                var meta=flow(symbol("M7 16 Q-4 4 7 1 Q18 4 7 16 M5 6 A2 2 0 1 0 9 6 A2 2 0 1 0 5 6","#a56a20"),ink(r.s("ville"),13,WINE,true),symbol("M1 3 H15 V15 H1 Z M1 7 H15 M4 0 V5 M12 0 V5","#a56a20"),ink(duration(r),13,WINE,false),symbol("M1 4 H16 V15 H1 Z M6 4 V1 H11 V4 M1 9 H16","#a56a20"),ink(r.s("type_stage"),13,WINE,false));
                long total=volume(r);var open=link(total+(total>1?" candidats":" candidat"),()->{render(2);offerFilter.setValue(t);});
                var more=new MenuButton("•••");more.getStyleClass().add("dots");var see=new MenuItem("Candidatures reçues");see.setOnAction(e->open.fire());more.getItems().add(see);
                var copy=new MenuItem("Dupliquer");copy.setOnAction(e->{var clone=new Row();clone.putAll(r);clone.remove("id");edit(clone);});more.getItems().add(copy);
                
                if(!r.s("statut").equals("CLOTUREE")){
                    var change=new MenuItem("Modifier");change.setOnAction(e->edit(r));more.getItems().add(change);var close=new MenuItem("Clôturer");close.setOnAction(e->{if(confirm("Fermer les candidatures pour "+t+" ?"))refresh(1,(c,id)->save(c,"UPDATE offres SET statut='CLOTUREE' WHERE entreprise_id=? AND id=? AND statut=?",id,r.s("id"),r.s("statut")));});more.getItems().add(close);
                }
                var pill=badge(r);pill.setText(offerState(r));if(!active(r))pill.setStyle("-fx-background-color:#efe1d3;-fx-padding:4 8;-fx-background-radius:7;");
                var heading=title(t);heading.setMinWidth(0);heading.setMinHeight(29);
                var box=new VBox(5,line(heading,gap(),pill,more),meta,flow(open,ink("  │  Échéance · "+date(r.s("date_limite")),13,WINE,false)));box.setPadding(new Insets(0,12,9,12));
                if(active(r)){
                    long days=LocalDate.parse(r.s("date_limite")).toEpochDay()-today().toEpochDay();
                    if(days<=2)((FlowPane)box.getChildren().get(2)).getChildren().add(legend("J−"+days,"#ffe5b2"));
                }
                var card=new VBox(5,image,box);card.setStyle("-fx-background-color:#fffbf6;-fx-border-color:#e1cbb8;-fx-border-radius:10;-fx-background-radius:10;");
                if(registry){
                    heading.setPrefWidth(270);meta.setPrefWidth(320);open.setPrefWidth(145);
                    var limit=new Label(date(r.s("date_limite")));limit.setPrefWidth(135);
                    heading.setGraphic(symbol("M1 18 H5 V11 H1 Z M8 18 H12 V6 H8 Z M15 18 H19 V1 H15 Z","#a76f12"));heading.setGraphicTextGap(12);
                    var item=line(heading,meta,open,limit,gap(),pill,more);item.getStyleClass().add("entry");
                    item.setPadding(new Insets(10));list.getChildren().addAll(item,new Separator());
                }else g.getChildren().add(card);
                cards.add(card);
            }
            if(!registry&&totalRows>6){
                footer.setAlignment(Pos.CENTER);footer.getChildren().add(new Label((pageNo[0]*6+1)+" – "+Math.min(totalRows,pageNo[0]*6+6)+" sur "+totalRows));
                var prev=action("‹",false,()->{pageNo[0]--;go[0].run();scroll.setVvalue(0);});
                prev.setDisable(pageNo[0]==0);footer.getChildren().add(prev);
                for(int pos=0;pos<(totalRows+5)/6;pos++){int pageIndex=pos;footer.getChildren().add(action(""+(pos+1),pos==pageNo[0],()->{pageNo[0]=pageIndex;go[0].run();scroll.setVvalue(0);}));}
            }
            if(!registry&&totalRows>6){
                var next=action("›",false,()->{pageNo[0]++;go[0].run();scroll.setVvalue(0);});
                next.setDisable((pageNo[0]+1)*6>=totalRows);footer.getChildren().add(next);
            }
            Runnable place=()->{int cols=g.getWidth()>=990?3:g.getWidth()>=660?2:1;if(g.getColumnConstraints().size()==cols)return;
                g.getColumnConstraints().clear();for(int j=0;j<cols;j++){var col=new ColumnConstraints();col.setPercentWidth(100.0/cols);g.getColumnConstraints().add(col);}
                for(int j=0;j<cards.size();j++)GridPane.setConstraints(cards.get(j),j%cols,j/cols);};
            place.run();g.widthProperty().addListener(o->place.run());host.getChildren().setAll(cards.isEmpty()?card(title("Aucune offre correspondante"),action("Réinitialiser",false,()->render(1))):registry?list:g);
        };
        go[0]=redraw;
        for(var c:List.of(city,type,state,sort))c.setOnAction(e->{pageNo[0]=0;redraw.run();});search.textProperty().addListener(o->{pageNo[0]=0;redraw.run();});redraw.run();
    }
    Label legend(String text,String color){var l=ink(text,12,WINE,true);l.setStyle(l.getStyle()+";-fx-background-color:"+color+";-fx-padding:5 8;-fx-background-radius:8;");return l;}
    static String duration(Row r){
        if(r.s("date_debut").isBlank()||r.s("date_fin").isBlank())return "Durée à préciser";
        var a=LocalDate.parse(r.s("date_debut"));var b=LocalDate.parse(r.s("date_fin")).plusDays(1);
        long days=java.time.temporal.ChronoUnit.DAYS.between(a,b);if(days>0&&days%30==0)return days/30+" mois";long months=java.time.temporal.ChronoUnit.MONTHS.between(a,b);
        return months>0&&(a.plusMonths(months).equals(b)||a.plusMonths(months).equals(b.minusDays(1)))?months+" mois":java.time.temporal.ChronoUnit.DAYS.between(a,b)+" j";
    }
    HBox person(Row a,Runnable click){
        var info=new VBox(3,ink(name(a),14,"#48291b",true),ink(a.s("titre"),12,WINE,false));info.setMinWidth(0);HBox.setHgrow(info,Priority.ALWAYS);
        var row=line(avatar(a.s("photo"),name(a),36),info,ink(date(a.s("date_candidature")),12,WINE,false),badge(a),link("•••",click));
        row.setPadding(new Insets(6));row.setCursor(javafx.scene.Cursor.HAND);row.setOnMouseClicked(e->click.run());return row;
    }
    String selectedStatus="";
    ComboBox<String> offerFilter;
    Runnable refreshList;
    void selectStatus(String s){selectedStatus=s;refreshList.run();}
    void applications(){
        selectedStatus="";var tabs=flow();var search=new TextField();search.setPromptText("Rechercher un candidat, une offre…");search.setPrefWidth(285);
        offerFilter=filter("Toutes les offres",data.apps,"titre");offerFilter.setPrefWidth(245);offerFilter.setMinWidth(220);var school=filter("Établissements",data.apps,"ecole");var city=filter("Toutes les villes",data.apps,"ville");
        var left=card();var right=card();right.setSpacing(18);
        var roster=new ScrollPane(left);roster.setFitToWidth(true);roster.setPrefHeight(Math.max(480,root.getHeight()-290));roster.setMinHeight(300);
        var columns=Atelier.columns(List.of(roster,right),55,925);
        var controls=flow(search,offerFilter,school,city);tabs.setHgap(10);
        var board=new HBox(12);var pane=new ScrollPane(board);pane.setPrefHeight(595);
        body.getChildren().addAll(line(heading("Candidatures reçues"),gap(),action("Liste",!kanban,()->{kanban=false;render(2);}),action("Tableau",kanban,()->{kanban=true;render(2);})),tabs,controls,kanban?pane:columns);
        refreshList=()->{
            tabs.getChildren().clear();
            for(String key:List.of("","DEPOSEE","PRESELECTIONNEE","ENTRETIEN","ACCEPTEE","REFUSEE","RETIREE")){
                if(key.equals("RETIREE")&&count(key)==0)continue;
                String s=key.isEmpty()?"Toutes":status(key)+"s";
                tabs.getChildren().add(tab(s+"    "+(key.isEmpty()?data.apps.size():count(key)),key.equals(selectedStatus),()->selectStatus(key)));
            }
            var rows=data.apps.stream().filter(a->(selectedStatus.isEmpty()||a.s("statut").equals(selectedStatus))&&matches(offerFilter,a.s("titre"))&&matches(school,a.s("ecole"))&&matches(city,a.s("ville"))&&(name(a)+" "+a.s("titre")+" "+a.s("ecole")).toLowerCase(Locale.ROOT).contains(search.getText().strip().toLowerCase(Locale.ROOT))).toList();
            if(kanban){
                board.getChildren().clear();
                for(String st:List.of("DEPOSEE","PRESELECTIONNEE","ENTRETIEN","ACCEPTEE","REFUSEE","RETIREE")){
                    var items=rows.stream().filter(a->a.s("statut").equals(st)).toList();
                    if(items.isEmpty()&&st.equals("RETIREE"))continue;
                    var col=new VBox(12,title(status(st)+"s  "+items.size()),new Separator());col.setPrefWidth(Math.max(228,(root.getWidth()-130)/5));col.setStyle("-fx-padding:10;-fx-background-color:#f6eadd;-fx-background-radius:9;");
                    for(var a:items)col.getChildren().add(card(line(avatar(a.s("photo"),name(a),40),title(name(a))),new Label(a.s("titre")),ink(a.s("ecole"),14,WINE,false),action("Voir le dossier →",false,()->dossier(a))));
                    board.getChildren().add(col);
                }return;
            }
            roster.setVvalue(0);left.getChildren().setAll(title("Liste des candidatures ("+rows.size()+")"));
            var head=line(ink("Candidat et offre",12,WINE,true),gap(),ink("Date de candidature      Statut             ",12,WINE,true));head.setStyle("-fx-padding:7;-fx-background-color:#f2e7da;");left.getChildren().add(head);
            right.getChildren().setAll(title("Dossier du candidat"),new Label("Aucun dossier sélectionné"));
            if(rows.isEmpty())left.getChildren().add(action("Aucun résultat · Réinitialiser",false,()->render(2)));
            for(var a:rows){
                Runnable pick=()->{
                    for(var node:left.getChildren())if(node.getUserData()!=null)node.setStyle(node.getUserData()==a?"-fx-background-color:#f5e4cd;-fx-background-radius:8;":"-fx-border-color:transparent transparent #eddfd0 transparent;");
                    detail(right,a);
                };
                var row=person(a,pick);row.setUserData(a);left.getChildren().add(row);
            }
            if(!rows.isEmpty()){left.getChildren().get(2).setStyle("-fx-background-color:#f5e4cd;-fx-background-radius:8;");detail(right,rows.getFirst());}
        };
        for(var c:List.of(offerFilter,school,city))c.setOnAction(e->refreshList.run());search.textProperty().addListener(o->refreshList.run());refreshList.run();
    }
    void detail(VBox v,Row a){
        var info=new VBox(5,title(name(a)),ink(a.s("titre"),14,WINE,true),ink(a.s("ecole")+" · "+a.s("ville"),13,WINE,false));info.setMinWidth(0);
        v.getChildren().setAll(title("Dossier du candidat"),line(avatar(a.s("photo"),name(a),87),info),new Separator(),line(title("Formation"),ink(a.s("filiere")+"   "+a.s("niveau"),13,WINE,true)),
            new Separator(),title("Motivation"),ink(a.s("lettre_motivation").isBlank()?"Aucune lettre jointe.":a.s("lettre_motivation"),13,"#443326",false));
        if(!a.s("statut").equals("RETIREE")&&!a.s("cv").isBlank())v.getChildren().add(line(ink("PDF   "+new java.io.File(a.s("cv")).getName(),13,WINE,true),gap(),action("Voir",false,()->openCV(a))));
        var bar=flow();
        if(a.s("statut").equals("DEPOSEE"))bar.getChildren().add(action("Présélectionner",false,()->decide(a,"PRESELECTIONNEE",null,"")));
        if(Set.of("DEPOSEE","PRESELECTIONNEE","ENTRETIEN").contains(a.s("statut")))bar.getChildren().add(action("Planifier un entretien",true,()->schedule(a)));
        bar.getChildren().add(link("Dossier et décisions  →",()->dossier(a)));
        var motivation=new ArrayList<Node>(v.getChildren().subList(4,7));v.getChildren().removeAll(motivation);
        var hero=line(avatar(a.s("photo"),name(a),74),info,badge(a));
        v.getChildren().set(0,hero);v.getChildren().set(1,new Region());
        var chips=matching(a);
        
        v.getChildren().add(chips);v.getChildren().addAll(motivation);v.getChildren().add(bar);
    }
    TextField field(VBox v,String title,String value){
        var t=new TextField(value);v.getChildren().addAll(new Label(title),t);return t;
    }
    DatePicker day(VBox v,String title,String value){
        var d=new DatePicker(value.isBlank()?null:LocalDate.parse(value));d.setEditable(false);d.setPrefWidth(165);d.setMaxWidth(Double.MAX_VALUE);v.getChildren().addAll(new Label(title),d);return d;
    }
    static final List<String> offerFields=List.of("titre","description","secteur","ville","type_stage","mode_travail","date_limite","date_debut","date_fin","nombre_places","remuneration","skills","niveau","filiere");
    static void deleteDraft(Connection c,String id,String prefix)throws SQLException{
        if(!prefix.matches("draft[.][a-f0-9-]{36}[.]"))throw new SQLException("Brouillon invalide");
        save(c,"DELETE FROM internova_entreprise_champs WHERE entreprise_id=? AND cle LIKE ?",id,prefix+"%");
    }
    FlowPane skillTags(String value){
        var tags=flow();for(String skill:value.split(","))if(!skill.isBlank())tags.getChildren().add(legend(skill.strip(),"#e5e7be"));return tags;
    }
    void edit(Row r){
        boolean fresh=r.s("id").isBlank();
        var v=card(line(heading(fresh?"Créer une offre de stage":"Modifier l’offre"),gap(),action("← Retour",false,()->render(1))));
        body.getChildren().setAll(v);scroll.setVvalue(0);
        var t=field(v,"Intitulé",r.s("titre"));var desc=new TextArea(r.s("description"));desc.setPrefRowCount(2);desc.setWrapText(true);v.getChildren().addAll(new Label("Missions du stage"),desc);
        var sector=field(v,"Secteur",r.getOrDefault("secteur",data.firm.s("secteur")));var city=field(v,"Ville",r.getOrDefault("ville",data.firm.s("ville")));
        var type=field(v,"Type de stage",r.getOrDefault("type_stage","PFE"));var mode=new ComboBox<String>();mode.getItems().addAll("PRESENTIEL","HYBRIDE","DISTANCIEL");mode.setValue(r.s("mode_travail").isEmpty()?"PRESENTIEL":r.s("mode_travail"));v.getChildren().addAll(new Label("Mode de travail"),mode);
        var dates=new FlowPane(15,8);dates.setPrefWrapLength(330);v.getChildren().add(dates);
        var a=new VBox(6);var b=new VBox(6);var d=new VBox(6);dates.getChildren().addAll(a,b,d);
        var end=day(a,"Date limite",r.s("date_limite"));var start=day(b,"Début",r.s("date_debut"));var finish=day(d,"Fin",r.s("date_fin"));
        var places=field(v,"Places",r.getOrDefault("nombre_places","1"));var amount=field(v,"Indemnité en DH",r.getOrDefault("remuneration","0"));
        var skills=field(v,"Compétences requises, séparées par des virgules",r.s("skills"));
        var level=field(v,"Niveau",r.getOrDefault("niveau",extra("offre."+r.s("id")+".niveau")));
        var track=field(v,"Filière",r.getOrDefault("filiere",extra("offre."+r.s("id")+".filiere")));
        var nodes=new ArrayList<Node>(v.getChildren());v.getChildren().clear();
        var fields=new GridPane();fields.setHgap(14);fields.setVgap(10);
        for(int i=0;i<3;i++){var col=new ColumnConstraints();col.setPercentWidth(33.33);fields.getColumnConstraints().add(col);}
        int index=0;
        for(int i=1;i<nodes.size();){
            if(nodes.get(i)==dates){fields.add(dates,0,3,3,1);i++;continue;}
            var label=nodes.get(i++);var input=nodes.get(i++);
            if(input instanceof Region region){region.setMinWidth(0);region.setMaxWidth(Double.MAX_VALUE);}
            var pair=new VBox(4,label,input);
            int[] positions={0,18,3,4,5,6,7,8,15,12,13};int pos=positions[index++];
            fields.add(pair,pos%3,pos/3,pos==0||pos==18||pos==15?3:1,1);
        }
        v.getChildren().addAll(nodes.getFirst(),fields);
        if(fresh)v.getChildren().add(action("Enregistrer le brouillon",false,()->{
            if(t.getText().isBlank()){alert("Indiquez un intitulé.");return;}
            var values=List.of(t.getText(),desc.getText(),sector.getText(),city.getText(),type.getText(),mode.getValue(),Objects.toString(end.getValue(),""),Objects.toString(start.getValue(),""),Objects.toString(finish.getValue(),""),places.getText(),amount.getText(),skills.getText(),level.getText(),track.getText());
            String draft=r.getOrDefault("draft","draft."+UUID.randomUUID()+".");
            refresh(1,(c,id)->{for(int j=0;j<values.size();j++)write(c,id,draft+offerFields.get(j),values.get(j));});
        }));
        var preview=card(title("Aperçu côté étudiant"));preview.setSpacing(13);
        Runnable sync=()->preview.getChildren().setAll(title("Aperçu côté étudiant"),illustration(t.getText(),240),big(t.getText()),new Label(level.getText()+" · "+track.getText()),new Label(data.firm.s("raison_sociale")+" · "+city.getText()),new Label(type.getText()+" · "+mode.getValue()),new Label(amount.getText()+" MAD / mois · "+places.getText()+" poste(s)"),new Label("Date limite · "+Objects.toString(end.getValue(),"")),skillTags(skills.getText()),ink(desc.getText(),15,WINE,false));
        for(var f:List.of(t,city,type,amount,places,skills,desc,level,track))f.textProperty().addListener(o->sync.run());
        mode.valueProperty().addListener(o->sync.run());end.valueProperty().addListener(o->sync.run());sync.run();
        body.getChildren().setAll(Atelier.columns(List.of(v,preview),62,930));
        v.getChildren().add(action("Soumettre pour validation  →",true,()->{
            try{
                var values=new ArrayList<Object>();
                for(var f:List.of(t,desc,sector,city,type)){String x=f.getText().strip();if(x.isEmpty()||x.length()>(f==t?200:f==desc?12000:f==sector?150:100))throw new IllegalArgumentException();values.add(x);}
                var salary=new BigDecimal(amount.getText().strip().replace(',','.')).setScale(2);int n=Integer.parseInt(places.getText().strip());
                if(n<1||salary.signum()<0||salary.precision()>10||end.getValue()==null||start.getValue()==null||finish.getValue()==null||end.getValue().isBefore(LocalDate.now())||end.getValue().isAfter(start.getValue())||start.getValue().isAfter(finish.getValue()))throw new IllegalArgumentException();
                Collections.addAll(values,mode.getValue(),start.getValue(),finish.getValue(),end.getValue(),n,salary);
                String skillsInput=skills.getText(),studyLevel=level.getText(),course=track.getText();if(!confirm("Soumettre cette offre ? Elle restera invisible aux étudiants jusqu’à validation."))return;
                refresh(1,(c,id)->{
                    values.add(id);
                    if(fresh)save(c,"INSERT INTO offres(titre,description,secteur,ville,type_stage,mode_travail,date_debut,date_fin,date_limite,nombre_places,remuneration,entreprise_id,statut) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,'EN_ATTENTE')",values.toArray());
                    else{
                        rows(c,"SELECT id FROM offres WHERE id=? AND entreprise_id=? FOR UPDATE",r.s("id"),id);
                        if(rows(c,"SELECT id FROM candidatures WHERE offre_id=? AND statut='ACCEPTEE' FOR UPDATE",r.s("id")).size()>n)
                            throw new IllegalArgumentException("Le nombre de places doit couvrir les candidatures déjà acceptées.");
                        values.add(r.s("id"));values.add(r.s("statut"));
                        save(c,"UPDATE offres SET titre=?,description=?,secteur=?,ville=?,type_stage=?,mode_travail=?,date_debut=?,date_fin=?,date_limite=?,nombre_places=?,remuneration=?,statut='EN_ATTENTE',responsable_id=NULL WHERE entreprise_id=? AND id=? AND statut=? AND statut<>'CLOTUREE'",values.toArray());
                    }
                    String oid=fresh?rows(c,"SELECT LAST_INSERT_ID() AS oid").getFirst().s("oid"):r.s("id");
                    write(c,id,"offre."+oid+".niveau",studyLevel);write(c,id,"offre."+oid+".filiere",course);
                    if(r.containsKey("draft"))deleteDraft(c,id,r.s("draft"));
                    try(var clear=c.prepareStatement("DELETE FROM offre_competences WHERE offre_id=?")){clear.setString(1,oid);clear.executeUpdate();}
                    for(String skill:skillsInput.split(",")){
                        String key=skill.strip();if(key.isEmpty())continue;
                        if(key.length()>100)throw new IllegalArgumentException("Compétence trop longue.");
                        try(var ps=c.prepareStatement("INSERT INTO competences(nom) VALUES(?) ON DUPLICATE KEY UPDATE id=id")){ps.setString(1,key);ps.executeUpdate();}
                        try(var ps=c.prepareStatement("INSERT INTO offre_competences(offre_id,competence_id) SELECT ?,id FROM competences WHERE nom=? ON DUPLICATE KEY UPDATE offre_id=offre_competences.offre_id")){ps.setString(1,oid);ps.setString(2,key);ps.executeUpdate();}
                    }
                });
            }catch(RuntimeException ex){alert("Vérifiez les champs, les places et le montant. Date limite à partir d’aujourd’hui, puis début et fin dans cet ordre.");}
        }));
    }
    void openCV(Row a){
                try{
                    var f=new java.io.File(a.s("cv")).getCanonicalFile();
                    if(!f.isFile()||!f.getName().toLowerCase(Locale.ROOT).endsWith(".pdf"))throw new java.io.IOException();
                    try(var in=new java.io.FileInputStream(f)){if(!Arrays.equals(in.readNBytes(5),"%PDF-".getBytes()))throw new java.io.IOException();}
                    if(confirm("Ouvrir "+f.getName()+" sur cet ordinateur ?"))java.awt.Desktop.getDesktop().open(f);
                }catch(Exception e){alert("PDF non disponible sur ce Mac. Le dossier contient uniquement un chemin local.");}
    }
    void dossier(Row a){
        var v=card(line(title(name(a)),gap(),badge(a)),ink(a.s("ecole")+" · "+a.s("filiere"),14,"#674331",false),
            title(a.s("titre")),new Label("Reçue le "+date(a.s("date_candidature"))),new Separator(),title("Lettre de motivation"),
            ink(a.s("lettre_motivation").isBlank()?"Aucune lettre jointe.":a.s("lettre_motivation"),14,"#492e1c",false));
        var stem=new Region();stem.setMinSize(2,25);stem.setMaxSize(2,25);stem.setStyle("-fx-background-color:#c99d54;");VBox.setMargin(stem,new Insets(-3,0,-3,4));
        var track=new VBox(0,line(new Circle(5,javafx.scene.paint.Color.DARKGOLDENROD),new Label(date(a.s("date_candidature"))+"   ·   Candidature reçue")),stem,line(new Circle(5,javafx.scene.paint.Color.DARKGOLDENROD),badge(a)));
        var side=new VBox(14,title("Suivi du dossier"),track,editor("Note interne · recrutement uniquement","candidat."+a.s("id")+".","Note interne"));
        if(!a.s("rdv").isBlank())side.getChildren().add(action("Compte rendu d’entretien",false,()->report(a)));
        body.getChildren().setAll(line(action("← Retour",false,()->render(page)),gap()),line(avatar(a.s("photo"),name(a),105),big(name(a)),badge(a)),new Separator(),Atelier.columns(List.of(v,side),62,900));
        v.getChildren().add(2,matching(a));scroll.setVvalue(0);
        if(!a.s("statut").equals("RETIREE")){
            if(!a.s("cv").isBlank())v.getChildren().add(action("Consulter le CV local",false,()->{
                openCV(a);
            }));else v.getChildren().add(new Label("Pas de CV joint."));
        }
        if(Set.of("DEPOSEE","PRESELECTIONNEE","ENTRETIEN").contains(a.s("statut"))){
            var buttons=flow();v.getChildren().addAll(new Separator(),buttons);
            if(a.s("statut").equals("DEPOSEE"))buttons.getChildren().add(action("Présélectionner",false,()->decide(a,"PRESELECTIONNEE",null,"")));
            buttons.getChildren().addAll(action("Accepter",true,()->decide(a,"ACCEPTEE",null,"")),action("Refuser",false,()->decide(a,"REFUSEE",null,"")));
            buttons.getChildren().add(action("Planifier un entretien",false,()->schedule(a)));
        }
    }
    void schedule(Row a){
            var form=card(heading(a.s("rdv").isEmpty()?"Planifier un entretien":"Modifier le rendez-vous"));
            var date=day(form,"Date · heure du Maroc",a.s("rdv").isEmpty()?"":a.s("rdv").substring(0,10));
            var time=field(form,"Heure (HH:mm)",a.s("rdv").isEmpty()?"10:00":a.s("rdv").substring(11));
            var length=new ComboBox<Integer>();length.getItems().addAll(15,30,45,60,90,120);
            length.setValue(minutes(a));form.getChildren().addAll(new Label("Durée en minutes"),length);
            var place=field(form,"Adresse ou lien de visioconférence",a.s("lieu"));
            form.getChildren().add(action("Planifier et notifier",true,()->{
                try{
                    var dt=LocalDateTime.of(date.getValue(),LocalTime.parse(time.getText().strip(),DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)));
                    String loc=place.getText().strip();
                    if(!dt.isAfter(LocalDateTime.now(ZoneId.of("Africa/Casablanca")))||loc.isEmpty()||loc.length()>255)throw new IllegalArgumentException();
                    decide(a,"ENTRETIEN",dt,loc,length.getValue());
                }catch(Exception e){alert("Indiquez une date future, une heure comme 14:30 et un lieu ou un lien.");}
            }));
            form.getChildren().add(1,line(avatar(a.s("photo"),name(a),54),title(name(a)+" · "+a.s("titre"))));
            form.getChildren().add(action("Annuler",false,this::dismiss));
            var availability=new VBox(12,title("Planning du jour"),new Separator());availability.setMinWidth(240);
            Runnable update=()->{
                availability.getChildren().remove(2,availability.getChildren().size());
                if(date.getValue()==null){availability.getChildren().add(new Label("Choisir une date"));return;}
                for(var event:scheduled())if(event.s("rdv").startsWith(date.getValue().toString()))availability.getChildren().add(legend(event.s("rdv").substring(11,16)+"   "+name(event),"#f1e2c9"));
                if(availability.getChildren().size()==2)availability.getChildren().add(new Label("Aucun entretien planifié"));
            };
            date.valueProperty().addListener(o->update.run());update.run();
            overlay(new VBox(Atelier.columns(List.of(form,availability),64,720)),Pos.CENTER,900);
    }
    int minutes(Row a){
        try{return Integer.parseInt(extra("duration."+a.s("id")));}catch(NumberFormatException bad){return 45;}
    }
    void decide(Row a,String next,LocalDateTime dt,String loc){decide(a,next,dt,loc,minutes(a));}
    void decide(Row a,String next,LocalDateTime dt,String loc,int minutes){
        String info=status(next)+" · "+a.s("titre")+(dt==null?"":" · "+dt.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))+" (Maroc) · "+loc);
        if(!confirm(name(a)+" recevra cette notification dans Internova.\n"+info+(dt!=null&&!data.agenda?"\nPremière utilisation : création de la table internova_rdv.":"")))return;
        refresh(dt==null?2:3,(c,id)->{
            if(dt!=null&&!agenda(c)){
                try(var st=c.createStatement()){st.executeUpdate(DDL);}
            }
            if(dt!=null){
                rows(c,"SELECT id FROM entreprises WHERE id=? FOR UPDATE",id);
                if(!rows(c,"SELECT r.candidature_id FROM internova_rdv r JOIN candidatures a ON a.id=r.candidature_id JOIN offres o ON o.id=a.offre_id LEFT JOIN internova_entreprise_champs x ON x.entreprise_id=o.entreprise_id AND x.cle=CONCAT('duration.',a.id) WHERE o.entreprise_id=? AND a.statut='ENTRETIEN' AND r.debut<? AND TIMESTAMPADD(MINUTE,COALESCE(CAST(x.valeur AS UNSIGNED),45),r.debut)>? AND a.id<>? FOR UPDATE",id,dt.plusMinutes(minutes),dt,a.s("id")).isEmpty())
                    throw new IllegalArgumentException("Vous avez déjà un entretien à cette heure.");
            }
            String oid=a.s("offre_id"),aid=a.s("id");
            var offers=rows(c,"SELECT nombre_places FROM offres WHERE id=? AND entreprise_id=? FOR UPDATE",oid,id);
            if(offers.size()!=1)throw new SQLException();
            var check=rows(c,"SELECT a.statut,s.utilisateur_id FROM candidatures a JOIN etudiants s ON s.id=a.etudiant_id WHERE a.id=? AND a.offre_id=? FOR UPDATE",aid,oid);
            if(check.size()!=1||!check.getFirst().s("statut").equals(a.s("statut")))throw new IllegalArgumentException("Le dossier a changé. Actualisez la liste.");
            if(next.equals("ACCEPTEE")&&rows(c,"SELECT id FROM candidatures WHERE offre_id=? AND statut='ACCEPTEE' FOR UPDATE",oid).size()>=Integer.parseInt(offers.getFirst().s("nombre_places")))throw new IllegalArgumentException("Toutes les places sont attribuées.");
            if(!next.equals(a.s("statut"))){
                save(c,"UPDATE candidatures SET statut=? WHERE id=? AND offre_id=?",next,aid,oid);
                save(c,"INSERT INTO historique_candidatures(candidature_id,ancien_statut,nouveau_statut,modifie_par) VALUES(?,?,?,?)",aid,a.s("statut"),next,data.firm.s("utilisateur_id"));
            }
            if(dt!=null)write(c,id,"duration."+aid,""+minutes);
            if(dt!=null)try(var p=c.prepareStatement("INSERT INTO internova_rdv(candidature_id,debut,lieu) VALUES(?,?,?) ON DUPLICATE KEY UPDATE debut=?,lieu=?")){
                p.setString(1,aid);p.setObject(2,dt);p.setString(3,loc);p.setObject(4,dt);p.setString(5,loc);p.executeUpdate();
            }
            save(c,"INSERT INTO notifications(utilisateur_id,titre,message) VALUES(?,?,?)",check.getFirst().s("utilisateur_id"),"Candidature · "+status(next),data.firm.s("raison_sociale")+" · "+info);
        });
    }
    YearMonth month=YearMonth.now(MOROCCO);
    boolean listMode;
    VBox nextMeetings(boolean compactView){
        var v=card(line(title(compactView?"Prochains entretiens":"À venir"),gap(),compactView?link("Tout voir  →",()->render(3)):new Region()));
        var now=LocalDateTime.now(MOROCCO).withSecond(0).withNano(0);
        for(var a:scheduled().stream().filter(a->!LocalDateTime.parse(a.s("rdv")).isBefore(now)).limit(compactView?2:4).toList()){
            String dt=a.s("rdv");
            var text=new VBox(4,ink(dt.substring(11,16)+"    "+date(dt),12,WINE,false),ink(name(a),15,"#42210f",true),ink(a.s("titre"),12,WINE,false),ink(a.s("lieu"),12,"#596034",true));text.setMinWidth(0);
            var box=line(compactView?title(dt.substring(8,10)):avatar(a.s("photo"),name(a),54),text,gap(),link("•••",()->dossier(a)));
            box.setStyle("-fx-padding:8;-fx-border-radius:8;-fx-border-color:#e6d6c2;");box.setCursor(javafx.scene.Cursor.HAND);box.setOnMouseClicked(e->dossier(a));v.getChildren().add(box);
        }
        if(v.getChildren().size()==1)v.getChildren().addAll(ink("Aucun entretien à venir.",14,WINE,false),action("Choisir un dossier",false,()->render(2)));
        return v;
    }
    void plan(){
        var options=data.apps.stream().filter(a->Set.of("DEPOSEE","PRESELECTIONNEE","ENTRETIEN").contains(a.s("statut"))).toList();
        if(options.isEmpty()){alert("Aucune candidature disponible pour un entretien.");return;}
        var dialog=new ChoiceDialog<String>(null,options.stream().map(a->name(a)+" · "+a.s("titre")+"  #"+a.s("id")).toList());
        dialog.setTitle("Planifier un entretien");dialog.setHeaderText("Choisir une candidature");dialog.initOwner(root.getScene().getWindow());
        dialog.showAndWait().ifPresent(s->options.stream().filter(a->s.endsWith("#"+a.s("id"))).findFirst().ifPresent(this::schedule));
    }
    void meetings(){
        if(week){weekly();return;}
        var label=month.format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.FRENCH));
        var bar=flow(big(Character.toUpperCase(label.charAt(0))+label.substring(1)),
            action("‹",false,()->{month=month.minusMonths(1);render(3);}),action("›",false,()->{month=month.plusMonths(1);render(3);}),
            action("Aujourd’hui",false,()->{month=YearMonth.now(MOROCCO);render(3);}),
            action("Semaine",false,()->{week=true;monday=month.equals(YearMonth.from(today()))?today().with(DayOfWeek.MONDAY):month.atDay(1).with(DayOfWeek.MONDAY);render(3);}),
            action("Mois",!listMode,()->{listMode=false;render(3);}),action("Liste",listMode,()->{listMode=true;render(3);}),
            action("+  Planifier un entretien",true,this::plan));
        bar.setHgap(14);body.getChildren().add(bar);
        var grid=new GridPane();
        for(int i=0;i<7;i++){
            var c=new ColumnConstraints();c.setPercentWidth(100.0/7);grid.getColumnConstraints().add(c);
            var h=ink(List.of("Lun.","Mar.","Mer.","Jeu.","Ven.","Sam.","Dim.").get(i),13,WINE,true);h.setMaxWidth(Double.MAX_VALUE);
            h.setStyle(h.getStyle()+"-fx-padding:9;-fx-alignment:center;-fx-background-color:#f3e7d8;");grid.add(h,i,0);
        }
        var list=card(heading("Mes entretiens"));int start=month.atDay(1).getDayOfWeek().getValue()-1;
        var schedule=scheduled();
        for(int i=0;i<((start+month.lengthOfMonth()+6)/7)*7;i++){
            int d=i-start+1;boolean valid=d>0&&d<=month.lengthOfMonth();boolean selected=valid&&month.atDay(d).equals(today());
            var cell=new VBox(5);cell.setMinWidth(0);cell.setMinHeight(82);
            cell.setStyle("-fx-padding:6;-fx-border-width:0 1 1 0;-fx-border-color:#e6d7c7;-fx-background-color:"+(selected?"#562d18":"#fffbf5")+";");
            if(valid){
                cell.getChildren().add(ink(""+d,15,selected?"white":WINE,true));
                for(var a:schedule)if(a.s("rdv").startsWith(month.atDay(d).toString())){
                    String time=a.s("rdv").substring(11,16);var b=action(time+"\n"+a.s("prenom"),false,()->dossier(a));b.setMinWidth(0);b.setMaxWidth(Double.MAX_VALUE);
                    b.setStyle("-fx-font-size:11;-fx-padding:5 2;-fx-background-color:"+(a.s("lieu").startsWith("http")?"#f4dfc3":"#e5e6cc")+";");
                    b.setTooltip(new Tooltip(name(a)+" · "+a.s("lieu")));cell.getChildren().add(b);
                    list.getChildren().addAll(line(ink(date(a.s("rdv"))+"  "+time,15,WINE,true),avatar(a.s("photo"),name(a),50),new VBox(5,title(name(a)),new Label(a.s("titre"))),gap(),legend(a.s("lieu").startsWith("http")?"Visioconférence":"Sur place","#e8e6c5"),action("Modifier",false,()->schedule(a)),action("Voir le dossier",true,()->dossier(a))),new Separator());
                }
            }
            grid.add(cell,i%7,1+i/7);
        }
        if(list.getChildren().size()==1)list.getChildren().add(new Label("Aucun rendez-vous ce mois-ci."));
        if(listMode){
            var rail=new VBox(18,miniMonth(),new Separator(),agenda(false),photo("Agenda_dore",155));rail.setStyle("-fx-background-color:#372012;-fx-padding:20;");
            body.getChildren().setAll(Atelier.columns(List.of(rail,new VBox(18,bar,list)),23,940));return;}var side=nextMeetings(false);
        for(var a:data.apps)if(a.s("statut").equals("ENTRETIEN")&&a.s("rdv").isEmpty())side.getChildren().add(action("À planifier · "+name(a),false,()->dossier(a)));
        side.getChildren().addAll(new Separator(),flow(legend("Visioconférence","#f4dfc3"),legend("Sur place","#e5e6cc")));
        body.getChildren().add(Atelier.columns(List.of(listMode?list:card(grid),side),66,900));
    }
    void report(Row a){
        overlay(card(action("Fermer",false,this::dismiss),big("Compte rendu d’entretien"),line(avatar(a.s("photo"),name(a),54),title(name(a)+" · "+a.s("titre"))),
            editor("Visible uniquement par l’équipe de recrutement","entretien."+a.s("id")+"."+a.s("rdv")+".","Présence","Points abordés","Points à approfondir","Prochaine étape")),Pos.CENTER,650);
    }
    void pending(){
        var first=data.apps.stream().filter(a->a.s("statut").equals("DEPOSEE")).findFirst();
        if(first.isPresent()){reminder(first.get());return;}
        var box=card(ink("ALERTES ET PRIORITÉS",16,"#b37d0a",true),line(big(count("DEPOSEE")+" dossiers sans réponse"),gap(),action("×",false,()->dismiss())));
        for(var a:data.apps)if(a.s("statut").equals("DEPOSEE"))
            box.getChildren().add(card(line(avatar(a.s("photo"),name(a),42),title(name(a))),ink(a.s("titre"),14,WINE,false),
                flow(action("Voir le dossier ↗",false,()->{dismiss();dossier(a);}),action("Rappel interne",false,()->reminder(a)))));
        drawer(box);
    }
    boolean due(Row a){
        var when=extra("rappel."+a.s("id"));
        return a.s("statut").equals("DEPOSEE")&&!when.isBlank()&&when.compareTo(LocalDateTime.now(MOROCCO).toString())<=0;
    }
    void reminder(Row a){
        String key="rappel."+a.s("id"),current=extra(key);
        var box=new VBox(10,ink("ALERTES ET PRIORITÉS",16,"#b37d0a",true),line(big(count("DEPOSEE")+" dossiers sans réponse"),gap(),action("×",false,this::dismiss)));
        var choices=new VBox(3);
        for(var candidate:data.apps)if(candidate.s("statut").equals("DEPOSEE")){
            var choose=link(name(candidate)+"   ·   "+candidate.s("titre"),()->reminder(candidate));
            choose.setGraphic(avatar(candidate.s("photo"),name(candidate),37));choose.setMaxWidth(Double.MAX_VALUE);choose.setAlignment(Pos.CENTER_LEFT);
            if(candidate==a)choose.setStyle("-fx-background-color:#fae6bf;-fx-padding:4;");
            choices.getChildren().add(choose);
        }
        var list=new ScrollPane(choices);list.setFitToWidth(true);list.setPrefHeight(150);
        box.getChildren().addAll(list,new Separator(),line(avatar(a.s("photo"),name(a),48),title(name(a)),gap(),link("Voir le dossier ↗",()->{dismiss();dossier(a);})),title("Rappel interne"));
        var date=day(box,"Échéance",current.isBlank()?today().plusDays(1).toString():current.substring(0,10));
        var hour=field(box,"Heure de Casablanca",current.isBlank()?"09:00":current.substring(11,16));
        var note=field(box,"Note interne",extra(key+".note"));
        box.getChildren().addAll(new Label("Visible dans les notifications à la prochaine actualisation."),
            flow(action("Annuler",false,this::dismiss),action("Enregistrer le rappel",true,()->{
                String text=note.getText().strip();
                LocalDateTime when;
                try{when=LocalDateTime.of(Objects.requireNonNull(date.getValue()),LocalTime.parse(hour.getText().strip(),DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)));}
                catch(DateTimeException|NullPointerException bad){alert("Date ou heure incorrecte.");return;}
                if(text.isEmpty()||!when.isAfter(LocalDateTime.now(MOROCCO))){alert("Ajoutez une note et une échéance future.");return;}
                refresh(page,(c,id)->{write(c,id,key,when.toString());write(c,id,key+".note",text);});
            })));
        if(!current.isBlank())box.getChildren().add(action("Retirer le rappel",false,()->refresh(page,(c,id)->{write(c,id,key,"");write(c,id,key+".note","");})));
        drawer(box);
    }
    int section;
    void teamEditor(boolean hr,Map<String,String> officeFiles){
        var fields=new LinkedHashMap<String,TextInputControl>();String prefix=hr?"rh.":"vie.";
        var layout=new VBox(13);var photos=new javafx.beans.property.SimpleStringProperty(extra("rh.photo"));
        var toggles=new LinkedHashMap<String,CheckBox>();
        if(hr){
            var left=new VBox(10);left.setAlignment(Pos.CENTER);
            var right=new VBox(10,big("Coordonnées du recrutement"));right.setPadding(new Insets(5,18,0,30));
            right.setStyle("-fx-border-width:0 0 0 1;-fx-border-color:#dbc7ac;");
            for(String key:List.of("Prénom","Nom","Fonction","E-mail professionnel","Téléphone professionnel")){
                var label=new Label(key);label.setMinWidth(210);
                var input=new TextField(extra(prefix+key));fields.put(key,input);HBox.setHgrow(input,Priority.ALWAYS);
                right.getChildren().add(line(label,input));
            }
            right.getChildren().addAll(new Separator(),title("Visibilité côté étudiant"));
            for(String key:List.of("E-mail professionnel","Téléphone professionnel")){
                var cb=new CheckBox("Afficher · "+key);String id="visible."+key;cb.setSelected("oui".equals(extra(prefix+id)));toggles.put(id,cb);right.getChildren().add(cb);
            }
            var holder=new StackPane();var person=title("");var role=new Label();
            Runnable show=()->{
                String label=(fields.get("Prénom").getText()+" "+fields.get("Nom").getText()).strip();
                person.setText(label);role.setText(fields.get("Fonction").getText());
                holder.getChildren().setAll(avatar(photos.get(),label.isEmpty()?"RH":label,180));
            };
            photos.addListener(o->show.run());for(String k:List.of("Prénom","Nom","Fonction"))fields.get(k).textProperty().addListener(o->show.run());show.run();
            left.getChildren().addAll(holder,person,role,flow(action("Changer la photo",false,()->chooseArt(photos::set)),action("Retirer",false,()->photos.set(""))));
            layout.getChildren().add(Atelier.columns(List.of(left,right),29,980));
        }else{
            var grid=new GridPane();grid.setHgap(18);int j=0;
            for(String key:List.of("Culture","Avantages","Encadrement et formation","Mode de travail")){
                var col=new ColumnConstraints();col.setPercentWidth(25);grid.getColumnConstraints().add(col);
                var input=new TextArea(extra(prefix+key));input.setPrefRowCount(2);input.setWrapText(true);input.setMinWidth(0);fields.put(key,input);
                var group=new VBox(8,title(key.equals("Culture")?"Culture d’entreprise":key),input);
                if(key.equals("Mode de travail")){var options=flow();for(String choice:List.of("Présentiel","Hybride","Télétravail"))options.getChildren().add(link(choice,()->input.setText(choice)));group.getChildren().add(options);}
                grid.add(group,j++,0);
            }
            layout.getChildren().add(grid);
        }
        layout.getChildren().addAll(new Separator(),line(gap(),action("Annuler",false,()->render(4)),action("Enregistrer les modifications",true,()->{
            Map<String,String> values=new LinkedHashMap<>(officeFiles);fields.forEach((k,v)->values.put(prefix+k,v.getText().strip()));
            toggles.forEach((k,v)->values.put(prefix+k,v.isSelected()?"oui":"non"));if(hr)values.put("rh.photo",photos.get());
            refresh(4,(c,id)->{for(var e:values.entrySet())write(c,id,e.getKey(),e.getValue());});
        })));body.getChildren().add(layout);
    }
    void profile(){
        var f=data.firm;var name=f.s("raison_sociale");
        var logo=new javafx.beans.property.SimpleStringProperty(f.s("logo"));
        var cover=new javafx.beans.property.SimpleStringProperty(extra("profil.couverture"));
        var banner=facade(cover.get());
        var changed=new Label("");
        Runnable mark=()->{if(changed.getScene()!=null)changed.setText("●  Modifications non enregistrées");};
        if(section!=3){
            var choose=action("Modifier la couverture",true,()->chooseArt(path->{
                if(section==0)cover.set(path);
                else refresh(4,(c,id)->write(c,id,"profil.couverture",path));
            }));
            choose.setGraphic(symbol("M1 5 H6 L8 2 H14 L16 5 H21 V18 H1 Z M7 11 A4 4 0 1 0 15 11 A4 4 0 1 0 7 11","#ffefdb"));
            choose.setStyle("-fx-background-radius:28;-fx-background-color:rgba(66,36,15,0.93);-fx-padding:8 17;");
            StackPane.setAlignment(choose,Pos.TOP_RIGHT);StackPane.setMargin(choose,new Insets(20,22,0,0));banner.getChildren().add(choose);
            cover.addListener((ob,old,path)->{
                var fresh=facade(path);fresh.getChildren().add(choose);body.getChildren().set(0,fresh);mark.run();
            });
        }
        body.getChildren().add(banner);
        var tabs=flow();var labelsTabs=List.of("Informations générales","Recrutement","Vie en entreprise","Aperçu public");
        for(int i=0;i<4;i++){int j=i;tabs.getChildren().add(tab(labelsTabs.get(i),section==i,()->{section=j;render(4);}));}
        var live=data.offers.stream().filter(this::active).sorted(Comparator.comparingLong(this::volume).reversed()).toList();
        int size=Math.max(88,Math.min(134,(int)(root.getWidth()*.084)));
        var logoHolder=new StackPane();logoHolder.setMinSize(size,70);logoHolder.setMaxSize(size,70);logoHolder.setPrefSize(size,70);
        Runnable updateLogo=()->{
            var markPic=companyLogo(logo.get(),name,size,false);markPic.setManaged(false);markPic.resizeRelocate(size*.18,70-size,size,size);
            logoHolder.getChildren().setAll(markPic);
        };
        updateLogo.run();logo.addListener((o,b,c)->{updateLogo.run();mark.run();});
        var caption=new VBox(2,ink(name,root.getWidth()>1350?34:26,"#402315",false),new Label(f.s("secteur")+"  ·  "+f.s("ville")));
        HBox.setMargin(caption,new Insets(0,0,0,size*.18));
        var identity=line(logoHolder,caption,gap());caption.setMaxHeight(Region.USE_PREF_SIZE);
        var preview=link(section==3?"←  Retour à l’édition":"Aperçu côté étudiant  ↗",()->{section=section==3?0:3;render(4);});
        preview.setUnderline(true);preview.setMinWidth(Region.USE_PREF_SIZE);
        var summary=line();summary.setSpacing(root.getWidth()>1500?25:10);summary.setMaxHeight(Region.USE_PREF_SIZE);
        if(section!=3){
            var change=action("Changer le logo",false,()->{if(section==0)chooseArt(logo::set);else chooseArt(path->refresh(4,(c,id)->save(c,"UPDATE entreprises SET logo=? WHERE id=?",path,id)));});
            change.setGraphic(symbol("M1 12 V17 H19 V12 M10 13 V1 M5 6 L10 1 L15 6",WINE));
            var remove=link("Retirer",()->{if(section==0)logo.set("");else if(confirm("Retirer le logo personnalisé ?"))refresh(4,(c,id)->save(c,"UPDATE entreprises SET logo='' WHERE id=?",id));});
            remove.setGraphic(symbol("M2 4 H16 M5 4 V17 H14 V4 M7 2 H12 M8 7 V14 M11 7 V14",WINE));
            var jobsLink=link(live.size()+" offres actives",()->render(1));
            jobsLink.setGraphic(symbol("M1 5 H21 V18 H1 Z M7 5 V1 H15 V5 M1 10 H21","#ac7209"));
            var values=List.of(name,f.s("secteur"),f.s("ville"),f.s("telephone"),f.s("adresse"),f.s("site_web"),f.s("description"),extra("profil.LinkedIn"),extra("profil.Technologies"),extra("profil.E-mail professionnel"),extra("profil.Taille de l’entreprise"),extra("profil.Année de création"),extra("profil.Type d’entreprise"));
            int percent=(int)Math.round(values.stream().filter(x->!x.isBlank()).count()*100.0/values.size());
            var progress=new ProgressBar(percent/100.0);progress.setPrefWidth(158);
            summary.getChildren().addAll(divider(),change,remove,divider(),jobsLink,divider(),new VBox(5,ink("Profil complété à "+percent+" %",15,WINE,false),progress),divider());
        }
        summary.getChildren().add(preview);
        VBox.setMargin(identity,new Insets(-9,0,0,0));
        body.getChildren().add(identity);
        if(root.getWidth()>=1270||section==3)identity.getChildren().add(summary);else body.getChildren().add(summary);
        VBox.setMargin(tabs,new Insets(-7,0,-9,0));body.getChildren().addAll(tabs,new Separator());
        if(section==1){teamEditor(true,Map.of());return;}
        if(section>=2){
            var photos=new HBox(14);
            var officeFiles=new LinkedHashMap<String,String>();
            for(String file:List.of("Open_space","Formation","Equipe")){
                String id="vie.image."+file;officeFiles.put(id,extra(id));int height=section==2?(int)(root.getWidth()*.166):185;
                var frame=new StackPane();frame.setMinWidth(0);frame.setPrefWidth(1);HBox.setHgrow(frame,Priority.ALWAYS);
                Runnable draw=()->{
                    frame.getChildren().clear();String path=officeFiles.get(id);Region art=null;
                    if(!path.isBlank()&&new java.io.File(path).isFile()){
                        var img=new javafx.scene.image.Image(new java.io.File(path).toURI().toString(),1300,800,true,true);
                        if(!img.isError()){images.put(id,img);art=picture(id,0,0,(int)img.getWidth(),(int)img.getHeight(),height);}
                    }
                    if(art==null&&atlas())art=photo(file,height);
                    if(art!=null)frame.getChildren().add(art);else if(section==2){var placeholder=new StackPane(new Label("Ajouter une photo"));placeholder.setPrefHeight(height);placeholder.setStyle("-fx-background-color:#f2e6d9;");frame.getChildren().add(placeholder);}
                };
                draw.run();
                if(section==2){
                    var swap=action("",false,()->{});swap.setGraphic(symbol("M2 18 L3 13 L14 2 L18 6 L7 17 Z M11 5 L15 9",WINE));swap.setAccessibleText("Changer la photo "+file);
                    swap.setOnAction(e->chooseArt(path->{officeFiles.put(id,path);draw.run();frame.getChildren().add(swap);}));
                    StackPane.setAlignment(swap,Pos.TOP_RIGHT);StackPane.setMargin(swap,new Insets(9));frame.getChildren().add(swap);
                }
                if(!frame.getChildren().isEmpty())photos.getChildren().add(frame);
            }
            if(section==2){body.getChildren().addAll(title("Nos bureaux"),photos);teamEditor(false,officeFiles);return;}
            var publicPage=new VBox(18,big("À propos de "+name),ink(f.s("description"),17,WINE,false),ink(extra("vie.Culture"),16,WINE,false),flow(new Label(f.s("ville")),new Label(extra("profil.Année de création")),new Label(extra("profil.Taille de l’entreprise")),legend(extra("profil.Technologies"),"#f3e4cd")),photos);
            var contacts=flow();
            for(String key:List.of("E-mail professionnel","Téléphone professionnel"))if("oui".equals(extra("rh.visible."+key))&&!extra("rh."+key).isBlank())contacts.getChildren().add(new Label(extra("rh."+key)));
            if(!contacts.getChildren().isEmpty())publicPage.getChildren().add(contacts);
            var jobs=card(title(live.size()+" offres de stage"));
            var all=link("Voir toutes les offres   →",()->render(1));for(var offer:live.stream().limit(3).toList())jobs.getChildren().add(card(title("Stage – "+offer.s("titre")),new Label(offer.s("ville")+"    │    "+duration(offer))));jobs.getChildren().add(all);
            body.getChildren().add(Atelier.columns(List.of(publicPage,jobs),68,900));return;
        }
        var v=new VBox(9);
        var keys=List.of("raison_sociale","secteur","ville","adresse","telephone","site_web");
        var labels=List.of("Raison sociale","Secteur","Ville","Adresse","Téléphone","Site web");
        var inputs=new ArrayList<TextField>();var fields=new ArrayList<VBox>();
        for(int i=0;i<keys.size();i++){var col=new VBox(5);inputs.add(field(col,labels.get(i),data.firm.s(keys.get(i))));fields.add(col);}
        var form=new GridPane();form.setHgap(25);form.setVgap(11);
        for(int i=0;i<3;i++){var cc=new ColumnConstraints();cc.setPercentWidth(100.0/3);form.getColumnConstraints().add(cc);}
        form.addRow(0,fields.get(0),fields.get(1),fields.get(2));form.addRow(1,fields.get(4),fields.get(3),fields.get(5));
        var extras=new LinkedHashMap<String,TextField>();
        for(String key:List.of("Taille de l’entreprise","Année de création","Type d’entreprise","E-mail professionnel","LinkedIn","Technologies")){
            var col=new VBox(5);int i=extras.size();extras.put(key,field(col,key,extra("profil."+key)));form.add(col,i%3,2+i/3);
        }
        v.getChildren().add(form);
        var desc=new TextArea(data.firm.s("description"));desc.setWrapText(true);desc.setPrefRowCount(2);
        form.setVgap(root.getWidth()>1500?15:8);
        String[] paths={"M1 5 H19 V17 H1 Z M6 5 V2 H14 V5 M1 10 H19","M1 5 L10 1 L19 5 L10 9 Z M1 10 L10 14 L19 10 M1 14 L10 18 L19 14","M10 19 Q-4 4 10 1 Q24 4 10 19 M8 7 A2 2 0 1 0 12 7 A2 2 0 1 0 8 7","M1 2 H6 L8 7 L5 9 Q7 13 11 14 L14 11 L19 14 V18 Q4 20 1 2 Z","M10 19 Q-4 4 10 1 Q24 4 10 19 M8 7 A2 2 0 1 0 12 7 A2 2 0 1 0 8 7","M8 6 L12 2 Q20 0 18 8 L14 12 M12 14 L8 18 Q0 20 2 12 L6 8 M6 14 L14 6","M1 18 Q1 11 8 11 Q15 11 15 18 M5 5 A3 3 0 1 0 11 5 A3 3 0 1 0 5 5 M14 3 Q19 6 14 9 M16 11 Q20 13 20 18","M2 4 H18 V18 H2 Z M2 8 H18 M6 1 V6 M14 1 V6","M2 18 H19 M4 18 V1 H13 V18 M13 8 H18 V18 M7 5 H10 M7 9 H10","M1 3 H19 V16 H1 Z M1 3 L10 11 L19 3","M1 1 H18 V18 H1 Z M5 7 V15 M5 4 V5 M9 7 V15 M9 10 Q15 4 15 12 V15"};
        int pos=0;
        for(Node item:form.getChildren()){
            var col=(VBox)item;var label=(Label)col.getChildren().getFirst();var input=(TextField)col.getChildren().getLast();
            label.setGraphic(symbol(paths[pos%paths.length],"#875111"));label.setGraphicTextGap(14);
            label.setStyle("-fx-font-size:15px;");col.setSpacing(3);VBox.setMargin(input,new Insets(0,0,0,34));
            input.setStyle("-fx-font-size:15px;-fx-padding:4 10;");
            input.textProperty().addListener(o->mark.run());
            
            if(pos==11)label.setGraphic(symbol(paths[1],"#875111"));
            List<String> options=switch(pos){
                case 1->List.of("Informatique","Finance","Industrie","Conseil","Télécommunications");
                case 2->List.of("Casablanca","Rabat","Tanger","Marrakech","Fès","Agadir");
                case 6->List.of("1 à 10 employés","11 à 50 employés","51 à 200 employés","201 à 500 employés","Plus de 500 employés");
                case 8->List.of("Entreprise privée","Entreprise publique","Association","Coopérative");
                default->List.of();
            };
            if(!options.isEmpty()){
                var cb=new ComboBox<String>();cb.getItems().addAll(options);cb.setEditable(true);cb.setMaxWidth(Double.MAX_VALUE);
                cb.setValue(input.getText());cb.getEditor().setText(input.getText());
                cb.getEditor().textProperty().addListener((obs,before,after)->{if(after!=null&&cb.getScene()!=null&&!input.getText().equals(after))input.setText(after);});
                cb.setStyle("-fx-font-size:15px;-fx-padding:0;");cb.getEditor().setStyle("-fx-background-color:transparent;-fx-padding:4 10;");
                VBox.setMargin(cb,new Insets(0,0,0,34));col.getChildren().set(1,cb);
            }
            if(pos==11){
                var tags=flow();tags.setHgap(5);tags.setVgap(3);VBox.setMargin(tags,new Insets(0,0,0,34));
                Runnable draw=()->{
                    tags.getChildren().clear();
                    var skills=new LinkedHashSet<String>();
                    for(String value:input.getText().split("[,;]"))if(!value.isBlank())skills.add(value.strip());
                    for(String skill:skills){
                        var chip=action(skill+"  ×",false,()->{skills.remove(skill);input.setText(String.join(", ",skills));});
                        chip.setStyle("-fx-font-size:13px;-fx-padding:4 8;-fx-background-color:#f4e6d3;-fx-border-width:0;");
                        tags.getChildren().add(chip);
                    }
                    var add=link(skills.isEmpty()?"Ajouter une technologie":"+",()->{
                        var dialog=new TextInputDialog();dialog.setHeaderText("Ajouter une technologie");dialog.initOwner(root.getScene().getWindow());
                        dialog.showAndWait().filter(x->!x.isBlank()).ifPresent(x->{skills.add(x.strip());input.setText(String.join(", ",skills));});
                    });tags.getChildren().add(add);
                };
                input.textProperty().addListener(o->draw.run());draw.run();col.getChildren().set(1,tags);
            }
            pos++;
        }
        desc.textProperty().addListener(o->mark.run());desc.setPrefHeight(64);desc.setStyle("-fx-font-size:15px;");
        VBox.setMargin(desc,new Insets(0,0,0,34));
        var presentation=new Label("Présentation",symbol("M1 1 H12 L17 6 V20 H1 Z M4 10 H14 M4 14 H14 M4 6 H9","#875111"));
        presentation.setGraphicTextGap(14);presentation.setStyle("-fx-font-size:15px;");
        v.getChildren().addAll(presentation,desc,new Separator(),line(changed,gap(),action("Annuler",false,()->render(4)),action("Enregistrer les modifications",true,()->{
            var args=new ArrayList<Object>();int[] sizes={200,150,100,255,30,255};
            for(int i=0;i<inputs.size();i++){
                String value=inputs.get(i).getText().strip();
                if((i<3&&value.isBlank())||value.length()>sizes[i]){alert("Vérifiez le champ "+labels.get(i));return;}args.add(value);
            }
            if(desc.getLength()>12000){alert("Présentation trop longue.");return;}
            var values=new LinkedHashMap<String,String>();extras.forEach((k,t)->values.put(k,t.getText().strip()));
            values.put("couverture",cover.get());args.add(desc.getText());args.add(logo.get());
            refresh(4,(c,id)->{for(var entry:values.entrySet())write(c,id,"profil."+entry.getKey(),entry.getValue());args.add(id);save(c,"UPDATE entreprises SET raison_sociale=?,secteur=?,ville=?,adresse=?,telephone=?,site_web=?,description=?,logo=? WHERE id=?",args.toArray());});
        })));
        body.getChildren().add(v);
    }
    boolean registry,kanban;
    boolean atlas(){return data.firm.s("raison_sociale").equalsIgnoreCase("Atlas Digital");}
    Region photo(String filename,int height){
        String key="entreprise/"+filename;
        var image=images.computeIfAbsent(key,x->new javafx.scene.image.Image(getClass().getResource("/images/"+x+".png").toExternalForm()));
        if(filename.equals("Agenda_dore")){var v=new javafx.scene.image.ImageView(image);v.setPreserveRatio(true);v.setFitHeight(height);var frame=new StackPane(v);frame.setMinWidth(0);v.fitWidthProperty().bind(frame.widthProperty());return frame;}
        return picture(key,0,0,(int)image.getWidth(),(int)image.getHeight(),height);
    }
    Region illustration(String text,int height){
        String t=text.toLowerCase(Locale.ROOT);
        return photo(t.contains("engineer")?"Data_engineering":t.contains("science")||t.contains("scientist")?"Data_scientist":t.contains("java")?"Java":t.contains("cloud")||t.contains("devops")?"DevOps":t.contains("web")?"Web":"BI",height);
    }
    void notifications(boolean unread){
        var notes=data.notes;
        long n=data.apps.stream().filter(this::due).count()+notes.stream().filter(r->r.s("lu").equals("0")).count();
        var box=new VBox(15,line(heading("Notifications"),legend(""+n,"#ffc549"),gap(),action("×",false,()->dismiss())),
            flow(action("Toutes",!unread,()->notifications(false)),action("Non lues ("+n+")",unread,()->notifications(true)),
            action("Tout marquer comme lu",false,()->refresh(page,(c,id)->{
                try(var ps=c.prepareStatement("UPDATE notifications SET lue=1 WHERE utilisateur_id=(SELECT utilisateur_id FROM entreprises WHERE id=?) AND lue=0")){
                    ps.setString(1,id);ps.executeUpdate();
                }
            }))));
        for(var a:data.apps)if(due(a))box.getChildren().add(card(title("Rappel · "+name(a)),ink(extra("rappel."+a.s("id")+".note"),15,WINE,false),action("Gérer le rappel",false,()->reminder(a))));
        String last="";
        for(var r:notes)if(!unread||r.s("lu").equals("0")){
            String stamp=r.s("date_creation"),day=stamp.length()>=10?stamp.substring(0,10):"";
            if(!day.equals(last)){
                last=day;box.getChildren().addAll(title(day.equals(today().toString())?"Aujourd’hui":day.equals(today().minusDays(1).toString())?"Hier":date(day)),new Separator());
            }
            String msg=r.s("message"),prefix="Dossier de démonstration n° ";
            Row app=msg.startsWith(prefix)?data.apps.stream().filter(a->a.s("id").equals(msg.substring(prefix.length()))).findFirst().orElse(null):null;
            var icon=symbol("M2 21 Q2 12 10 12 Q18 12 18 21 M6 6 A4 4 0 1 0 14 6 A4 4 0 1 0 6 6 M19 5 H27 M23 1 V9",WINE);
            var info=new VBox(6,title(r.s("titre")),ink(app==null?msg:name(app)+" · "+app.s("titre"),14,WINE,false));info.setMinWidth(0);HBox.setHgrow(info,Priority.ALWAYS);
            var actions=new VBox(6,new Label(stamp.length()>=16?stamp.substring(11,16):""));actions.setAlignment(Pos.CENTER_RIGHT);
            if(app!=null)actions.getChildren().add(link("Ouvrir le dossier →",()->{render(2);dossier(app);}));
            box.getChildren().add(card(line(ink(r.s("lu").equals("0")?"●":" ",15,"#d9950a",false),icon,info,actions)));
        }
        if(box.getChildren().size()==2)box.getChildren().add(new Label("Aucune notification"));
        box.getChildren().addAll(new Separator(),link("Préférences de notification",this::preferences));
        drawer(box);
    }
    final StackPane layers=new StackPane(scroll);
    void dismiss(){
        if(layers.getChildren().size()>1)layers.getChildren().remove(1,layers.getChildren().size());
        scroll.setDisable(false);scroll.setOpacity(1);scroll.getStyleClass().remove("covered");
    }
    void overlay(VBox content,Pos position,double width){
        dismiss();
        var shade=new Region();shade.setStyle("-fx-background-color:rgba(35,18,10,.40);");
        shade.setOnMouseClicked(e->dismiss());
        scroll.setDisable(true);scroll.setOpacity(1);scroll.getStyleClass().add("covered");if(position==Pos.TOP_RIGHT)shade.setStyle("-fx-background-color:transparent;");
        content.setStyle("-fx-background-color:#fff8ef;-fx-padding:25;-fx-spacing:15;-fx-border-color:#cc982e;-fx-border-width:0 0 0 2;");
        var view=new ScrollPane(content);view.setFitToWidth(true);
        view.setMaxWidth(width);
        if(position==Pos.TOP_RIGHT){StackPane.setMargin(view,new Insets(3,14,0,0));view.setStyle("-fx-effect:dropshadow(gaussian,#49251133,16,0,0,6);");}
        if(position!=Pos.CENTER_RIGHT)view.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane.setAlignment(view,position);layers.getChildren().addAll(shade,view);
        view.setOnKeyPressed(e->{if(e.getCode()==javafx.scene.input.KeyCode.ESCAPE)dismiss();});
        view.requestFocus();
    }
    void preferences(){
        var show=new CheckBox("Afficher le point des notifications non lues");show.setSelected(!extra("prefs.dot").equals("off"));
        var first=new CheckBox("Ouvrir directement les notifications non lues");first.setSelected(extra("prefs.unread").equals("on"));
        drawer(new VBox(18,line(big("Paramètres du compte"),gap(),link("×",this::dismiss)),title("Notifications"),show,first,
            line(action("Annuler",false,this::dismiss),action("Enregistrer",true,()->{
                String dot=show.isSelected()?"on":"off",filter=first.isSelected()?"on":"off";
                dismiss();refresh(page,(c,id)->{write(c,id,"prefs.dot",dot);write(c,id,"prefs.unread",filter);});
            }))));
    }
    Button accountItem(String label,String path,Runnable run){
        var b=tab(label,false,run);b.setGraphic(symbol(path,"#996212"));b.setMaxWidth(Double.MAX_VALUE);b.setAlignment(Pos.CENTER_LEFT);b.setGraphicTextGap(16);return b;
    }
    void accountMenu(){
        if(data==null)return;
        var firm=data.firm.s("raison_sociale");
        overlay(new VBox(9,line(atlasSafe(firm)?photoMark():avatar(data.firm.s("logo"),firm,42),new VBox(title(firm),new Label("Compte entreprise"))),new Separator(),
            accountItem("Mon entreprise","M1 22 H24 M4 22 V2 H16 V22 M16 9 H22 V22 M8 7 H12 M8 12 H12 M8 17 H12",()->render(4)),
            accountItem("Mes stagiaires","M1 21 Q1 13 10 13 Q19 13 19 21 M6 6 A4 4 0 1 0 14 6 A4 4 0 1 0 6 6 M17 3 Q23 7 17 11 M20 14 Q25 15 25 21",()->render(5)),
            accountItem("Paramètres du compte","M12 1 L22 7 V17 L12 23 L2 17 V7 Z M8 12 A4 4 0 1 0 16 12 A4 4 0 1 0 8 12",this::preferences),
            new Separator(),accountItem("Actualiser","M21 9 A10 10 0 1 0 21 16 M21 2 V9 H14",()->{dismiss();refresh(page,null);}),
            accountItem("Déconnexion","M13 2 H2 V22 H13 M8 12 H24 M18 6 L24 12 L18 18",()->{closed=true;exit.run();})),Pos.TOP_RIGHT,320);
    }
    void drawer(VBox content){
        overlay(content,Pos.CENTER_RIGHT,Math.max(460,root.getWidth()*.40));
    }
    String extra(String key){return data.firm.s("extra."+key);}
    static void write(Connection c,String id,String key,String value)throws SQLException{
        try(var ps=c.prepareStatement("INSERT INTO internova_entreprise_champs(entreprise_id,cle,valeur) VALUES(?,?,?) ON DUPLICATE KEY UPDATE valeur=?")){
            ps.setString(1,id);ps.setString(2,key);ps.setString(3,value);ps.setString(4,value);ps.executeUpdate();
        }
    }
    VBox editor(String heading,String prefix,String... fields){
        var box=card(title(heading));box.setSpacing(10);var inputs=new LinkedHashMap<String,TextInputControl>();
        for(String label:fields){
            var input=new TextArea(extra(prefix+label));input.setWrapText(true);input.setPrefRowCount(2);
            inputs.put(prefix+label,input);box.getChildren().addAll(new Label(label),input);
        }
        box.getChildren().add(action("Enregistrer",true,()->{
            var values=new LinkedHashMap<String,String>();inputs.forEach((key,f)->values.put(key,f.getText().strip()));
            refresh(page,(c,id)->{for(var entry:values.entrySet())write(c,id,entry.getKey(),entry.getValue());});
        }));
        return box;
    }
    void trainees(){
        var search=new TextField();search.setPromptText("Rechercher un stagiaire…");search.setPrefWidth(340);
        var stages=data.apps.stream().filter(a->Set.of("CONFIRMEE","EN_COURS","TERMINEE").contains(a.s("affectation"))).toList();
        var school=filter("Établissement",stages,"ecole");
        var tabs=flow();var cards=flow();cards.setHgap(18);
        var labels=List.of("Tous","À venir","En cours","Terminés");
        var states=List.of("","CONFIRMEE","EN_COURS","TERMINEE");
        int[] current={0};
        Runnable renderCards=()->{
            cards.getChildren().clear();
            for(var a:stages){
                int index=states.indexOf(a.s("affectation"));
                if(current[0]!=0&&index!=current[0]||!matches(school,a.s("ecole"))||!name(a).toLowerCase(Locale.ROOT).contains(search.getText().strip().toLowerCase(Locale.ROOT)))continue;
                var tile=card(line(avatar(a.s("photo"),name(a),90),new VBox(6,title(name(a)),ink(a.s("titre"),16,WINE,false),legend(index==3?"Terminé":labels.get(index),"#e6eacb"))),
                    new Separator(),new Label(a.s("ecole")),new Label(date(a.s("date_debut"))+" – "+date(a.s("date_fin"))),
                    new Label("Encadrant · "+extra("stage."+a.s("affectation_id")+".Encadrant")),new Separator(),action("Ouvrir le dossier   →",false,()->stage(a,0)));
                tile.prefWidthProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(()->Math.max(300,(body.getWidth()-72)/(body.getWidth()>1120?3:body.getWidth()>760?2:1)-16),body.widthProperty()));tile.setSpacing(18);
                if(index==2&&!a.s("date_debut").isBlank()&&!a.s("date_fin").isBlank()){
                    var start=LocalDate.parse(a.s("date_debut"));var end=LocalDate.parse(a.s("date_fin"));
                    double ratio=Math.clamp((today().toEpochDay()-start.toEpochDay())/(double)Math.max(1,end.toEpochDay()-start.toEpochDay()),0,1);
                    tile.getChildren().add(5,line(new Label("Temps écoulé · "+Math.round(100*ratio)+" %"),new ProgressBar(ratio)));
                }
                cards.getChildren().add(tile);
            }
            if(cards.getChildren().isEmpty())cards.getChildren().add(new Label("Aucun stagiaire correspondant."));
        };
        for(int i=0;i<4;i++){int j=i;
            tabs.getChildren().add(tab(labels.get(i)+"   "+stages.stream().filter(a->j==0||states.get(j).equals(a.s("affectation"))).count(),i==0,()->{current[0]=j;for(int x=0;x<tabs.getChildren().size();x++)tabs.getChildren().get(x).getStyleClass().setAll("button",x==j?"selectedTab":"plainTab");renderCards.run();}));
        }
        search.textProperty().addListener(o->renderCards.run());school.setOnAction(e->renderCards.run());
        body.getChildren().addAll(heading("Mes stagiaires"),tabs,new Separator(),flow(search,school),cards);renderCards.run();
        if(!stages.isEmpty()){
            var todo=line(ink("À traiter",24,"#ffe8bc",true),gap(),action("Documents · "+name(stages.getFirst()),false,()->stage(stages.getFirst(),1)));
            stages.stream().filter(a->"TERMINEE".equals(a.s("affectation"))).findFirst().ifPresent(a->todo.getChildren().add(action("Évaluer · "+name(a),false,()->stage(a,2))));
            todo.setStyle("-fx-background-color:#422514;-fx-padding:18 22;-fx-background-radius:8;");body.getChildren().add(todo);
        }
    }
    void stage(Row a,int tab){
        var tabs=flow();var labels=List.of("Suivi","Documents","Évaluation");
        for(int i=0;i<3;i++){int j=i;tabs.getChildren().add(tab(labels.get(i),tab==i,()->stage(a,j)));}
        String key="stage."+a.s("affectation_id")+".";
        body.getChildren().setAll(link("←   Mes stagiaires",()->render(5)),line(avatar(a.s("photo"),name(a),92),new VBox(6,big(name(a)),new Label(a.s("titre")+"  ·  "+a.s("ecole")+"  ·  "+date(a.s("date_debut"))+" – "+date(a.s("date_fin"))))),new Separator(),tabs,new Separator());
        if(tab==0){
            var from=LocalDate.parse(a.s("date_debut"));var to=LocalDate.parse(a.s("date_fin"));
            double fraction=Math.clamp((double)(today().toEpochDay()-from.toEpochDay())/Math.max(1,to.toEpochDay()-from.toEpochDay()),0,1);
            var bar=new ProgressBar(fraction);bar.setPrefHeight(11);bar.setMaxWidth(Double.MAX_VALUE);
            body.getChildren().addAll(line(title(date(a.s("date_debut"))),gap(),title(date(a.s("date_fin")))),bar,new Label(Math.round(100*fraction)+" % du temps écoulé"),Atelier.columns(List.of(
                editor("Objectifs du stage",key,"Objectifs","Dernier échange"),editor("Encadrement",key,"Encadrant","Prochain point","Note interne")),60,840));
        }else if(tab==1){
            documents(a,PiecesEntreprise.TYPES.getFirst());
        }else{
            var draft=editor("Bilan de fin de stage · brouillon privé",key,"Missions réalisées","Compétences développées","Retour au stagiaire","Axes de progression");
            var prepare=action("Préparer l’attestation",true,()->{
                var file=choosePdf(false,"Attestation");if(file==null)return;
                String firm=data.firm.s("raison_sociale");
                pdfTask((c,id)->java.nio.file.Files.write(file.toPath(),PiecesEntreprise.attestation(firm,name(a),a.s("titre"),date(a.s("date_debut"))+" – "+date(a.s("date_fin"))),java.nio.file.StandardOpenOption.CREATE_NEW),path->alert("Projet généré pour signature."));
            });
            prepare.setDisable(!a.s("affectation").equals("TERMINEE"));
            draft.setSpacing(12);var icon=photo("Diplome",150);icon.setMaxWidth(155);
            var right=card(icon,big("Attestation de stage"),new Label(date(a.s("date_debut"))+" – "+date(a.s("date_fin"))),new Separator(),prepare,ink("Disponible pour un stage terminé. Choisissez un nouveau nom de fichier.",14,WINE,false));
            right.setAlignment(Pos.CENTER);body.getChildren().add(Atelier.columns(List.of(draft,right),62,850));
        }
    }
    private long generation;
    private <T> void pdfTask(CallablePDF<T> work,java.util.function.Consumer<T> done){
        long ticket=++generation;root.setDisable(true);
        String account=email;
        Thread.startVirtualThread(()->{
            try(var c=DatabaseConnection.getConnection()){
                T result=work.run(c,owner(c,account).s("id"));
                Platform.runLater(()->{if(closed||ticket!=generation)return;root.setDisable(false);done.accept(result);});
            }catch(Exception e){
                Platform.runLater(()->{if(closed||ticket!=generation)return;root.setDisable(false);
                    alert(e instanceof SQLIntegrityConstraintViolationException?"Version déjà déposée ou dossier indisponible.":"Opération impossible. Vérifiez le dossier, MySQL et le PDF non protégé (5 Mo maximum).");});
            }
        });
    }
    interface CallablePDF<T>{T run(Connection connection,String firm)throws Exception;}
    java.io.File choosePdf(boolean read,String name){
        var fc=new javafx.stage.FileChooser();fc.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("PDF","*.pdf","*.PDF"));
        if(!read)fc.setInitialFileName(name+".pdf");
        return read?fc.showOpenDialog(root.getScene().getWindow()):fc.showSaveDialog(root.getScene().getWindow());
    }
    void documents(Row a,String kind){
        var pane=documentPanel(a,kind,PiecesEntreprise.TYPES);
        String stage=a.s("affectation_id");
        loadDocuments(pane,stage,kind);
    }
    VBox documentPanel(Row a,String kind,List<String> kinds){
        String stage=a.s("affectation_id");
        var menu=card(heading("Pièces du stage"));var pane=card(title(kind));
        for(String type:kinds)menu.getChildren().add(action(type,type.equals(kind),()->documents(a,type)));
        var deposit=action("Déposer une version PDF",true,()->{
            var file=choosePdf(true,kind);if(file==null)return;
            pdfTask((c,id)->{try(var in=new java.io.FileInputStream(file)){PiecesEntreprise.store(c,id,stage,kind,in.readNBytes(PiecesEntreprise.MAX+1));}return true;},ok->documents(a,kind));
        });
        menu.getChildren().addAll(new Separator(),deposit,ink("Versions internes à l’entreprise. Aucun transfert automatique des PDF locaux de l’étudiant.",14,WINE,false));
        var grid=Atelier.columns(List.of(menu,pane),35,870);
        if(body.getChildren().size()>5)body.getChildren().remove(5,body.getChildren().size());
        body.getChildren().add(grid);
        return pane;
    }
    void loadDocuments(VBox pane,String stage,String kind){
        pdfTask((c,id)->PiecesEntreprise.versions(c,id,stage,kind),versions->{
            if(versions.isEmpty()){pane.getChildren().add(new Label("Aucune version déposée."));return;}
            var history=new ComboBox<String>();var display=new StackPane();var actions=flow();
            for(var version:versions)history.getItems().add(version.s("depot")+"   #"+version.s("id"));
            pane.getChildren().addAll(flow(title("Historique des versions"),history),actions,display);
            history.getSelectionModel().selectedIndexProperty().addListener((o,old,value)->{
                if(value.intValue()<0)return;
                var v=versions.get(value.intValue());
                actions.getChildren().clear();display.getChildren().clear();
                pdfTask((c,id)->{var bytes=PiecesEntreprise.fetch(c,id,stage,kind,v.s("id"));return new byte[][]{bytes,PiecesEntreprise.preview(bytes)};},files->{
                    var image=new javafx.scene.image.ImageView(new javafx.scene.image.Image(new java.io.ByteArrayInputStream(files[1])));
                    image.setPreserveRatio(true);image.setFitHeight(420);display.getChildren().add(image);
                    actions.getChildren().add(action("Télécharger",false,()->{
                        var file=choosePdf(false,kind);if(file!=null)pdfTask((c,id)->java.nio.file.Files.write(file.toPath(),files[0],java.nio.file.StandardOpenOption.CREATE_NEW),path->alert("Version enregistrée."));
                    }));
                });
            });
            history.getSelectionModel().selectFirst();
        });
    }
    LocalDate monday=today().with(java.time.DayOfWeek.MONDAY);
    boolean week=true;
    VBox agenda(boolean home){
        var v=new VBox(9);if(home)v.setPadding(new Insets(0,22,0,22));
        var next=scheduled().stream().filter(a->!LocalDateTime.parse(a.s("rdv")).isBefore(LocalDateTime.now(MOROCCO).withSecond(0).withNano(0))).findFirst();
        if(home){
            v.spacingProperty().bind(homeSize(6,.06,180));
            next.ifPresentOrElse(a->{
                String dt=a.s("rdv"),place=a.s("lieu");
                String when=(dt.startsWith(today().toString())?"":date(dt)+" · ")+dt.substring(11,16);
                var buttons=line();buttons.setSpacing(5);
                if(place.startsWith("https://")){
                    var join=action("Rejoindre la visio",false,()->{try{java.awt.Desktop.getDesktop().browse(java.net.URI.create(place));}catch(Exception ex){alert("Lien indisponible");}});
                    join.setStyle("-fx-font-size:13px;-fx-padding:5 8;-fx-text-fill:#ffcf60;-fx-background-color:transparent;-fx-border-color:#d39b2c;");buttons.getChildren().add(join);
                }
                var see=link("Voir le dossier ↗",()->dossier(a));see.setStyle("-fx-text-fill:white;-fx-font-size:13px;");
                buttons.getChildren().add(see);
                var event=new VBox(4,ink(when+" · "+name(a),16,"white",true),ink(a.s("titre"),14,"#f7e9d2",false),buttons);
                event.setStyle("-fx-border-width:0 0 0 2;-fx-border-color:#cc9c32;-fx-padding:0 0 0 14;");
                var dot=new Circle(5,javafx.scene.paint.Color.web("#442617"));dot.setStroke(javafx.scene.paint.Color.GOLD);dot.setTranslateX(-4);
                var marker=new StackPane(event,dot);marker.setAlignment(Pos.TOP_LEFT);v.getChildren().add(marker);
            },()->{
                var planButton=action("+  Planifier un entretien",false,this::plan);
                planButton.setMaxWidth(Double.MAX_VALUE);planButton.setStyle("-fx-border-radius:22;-fx-text-fill:#ffda80;-fx-background-color:transparent;-fx-border-color:#d2a24f;-fx-padding:8 14;");
                var empty=new VBox(10,ink("Aucun entretien à venir",17,"#fff5df",false),planButton);
                empty.setStyle("-fx-border-width:0 0 0 2;-fx-border-color:#d3a03d;-fx-padding:5 0 5 14;");
                v.getChildren().add(empty);
            });
            v.getChildren().add(priority("Tous les entretiens",()->render(3)));return v;
        }
        if(!home)v.getChildren().add(ink("Prochain entretien",20,"#fff5df",false));
        next.ifPresentOrElse(a->{
            String dt=a.s("rdv");
            v.getChildren().addAll(ink(date(dt)+"  ·  "+dt.substring(11,16),15,"#f6cc76",false),ink(name(a),19,"white",true),ink(a.s("titre"),15,"white",false));
            if(a.s("lieu").startsWith("https://"))v.getChildren().add(action("Rejoindre la visio",false,()->{try{java.awt.Desktop.getDesktop().browse(java.net.URI.create(a.s("lieu")));}catch(Exception ex){alert("Lien indisponible");}}));
            v.getChildren().add(action("Voir le dossier  ↗",false,()->dossier(a)));
            if(!home)v.getChildren().add(action("Reprogrammer",false,()->schedule(a)));
        },()->v.getChildren().add(ink("Aucun entretien à venir",15,"white",false)));
        if(home)v.getChildren().add(action("Tous les entretiens  →",false,()->render(3)));
        for(Node n:v.getChildren())if(n instanceof Button b){b.getStyleClass().setAll("button","agendaLink");b.setMaxWidth(Double.MAX_VALUE);}
        return v;
    }
    VBox miniMonth(){
        var ym=YearMonth.from(monday.plusDays(3));var grid=new GridPane();grid.setVgap(3);
        for(int k=0;k<7;k++){var col=new ColumnConstraints();col.setPercentWidth(100.0/7);grid.getColumnConstraints().add(col);grid.add(ink(new String[]{"Lu","Ma","Me","Je","Ve","Sa","Di"}[k],12,"#ebd4b9",false),k,0);}
        for(int k=1;k<=ym.lengthOfMonth();k++){
            var day=ym.atDay(k);int pos=ym.atDay(1).getDayOfWeek().getValue()+k-2;
            var b=action(""+k,false,()->{monday=day.with(DayOfWeek.MONDAY);render(3);});
            b.getStyleClass().setAll("button",day.equals(today())?"calendarToday":"calendarDay");
            grid.add(b,pos%7,1+pos/7);
        }
        return new VBox(12,ink(ym.format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.FRENCH)),24,"white",false),grid);
    }
    void weekly(){
        var grid=new GridPane();grid.setGridLinesVisible(false);
        for(int i=0;i<8;i++){
            var col=new ColumnConstraints();col.setPercentWidth(i==0?9:13);grid.getColumnConstraints().add(col);
            var day=monday.plusDays(i-1);
            grid.add(title(i==0?"":day.format(DateTimeFormatter.ofPattern("EEE d",Locale.FRENCH))),i,0);
        }
        var appointments=scheduled().stream().filter(a->{var d=LocalDate.parse(a.s("rdv").substring(0,10));return !d.isBefore(monday)&&d.isBefore(monday.plusWeeks(1));}).toList();
        int start=9,end=16;
        for(var a:appointments){int h=LocalDateTime.parse(a.s("rdv")).getHour();start=Math.min(start,h);end=Math.max(end,h);}
        for(int h=start;h<=end;h++){
            grid.add(new Label(h+" h"),0,h-start+1);
            for(int i=0;i<7;i++){
                var cell=new VBox(2);cell.setMinHeight(66);cell.setStyle("-fx-border-color:#e6d5c0;-fx-border-width:0.5;-fx-padding:4;");
                for(var a:appointments){
                    var dt=LocalDateTime.parse(a.s("rdv"));
                    if(dt.getHour()==h&&dt.toLocalDate().equals(monday.plusDays(i))){
                        var b=action(name(a)+"\n"+dt.toLocalTime(),false,()->dossier(a));b.setMinWidth(0);b.setMaxWidth(Double.MAX_VALUE);
                        b.setStyle("-fx-background-color:"+(a.s("lieu").startsWith("http")?"#ffe1a9":"#e1e5c6")+";-fx-padding:6;");cell.getChildren().add(b);
                    }
                }
                grid.add(cell,i+1,h-start+1);
            }
        }
        var side=new VBox(20,miniMonth(),new Separator(),agenda(false),photo("Agenda_dore",145));side.setStyle("-fx-background-color:#321e12;-fx-padding:20;");
        
        var fmt=DateTimeFormatter.ofPattern("d MMM",Locale.FRENCH);
        var main=new VBox(18,line(big("Mes entretiens"),gap(),action("+  Planifier un entretien",true,this::plan)),
            flow(big(monday.format(fmt)+" – "+monday.plusDays(6).format(fmt)),action("‹",false,()->{monday=monday.minusWeeks(1);render(3);}),action("›",false,()->{monday=monday.plusWeeks(1);render(3);}),
            action("Aujourd’hui",false,()->{monday=today().with(DayOfWeek.MONDAY);render(3);}),
            action("Semaine",true,()->render(3)),action("Mois",false,()->{week=false;listMode=false;month=YearMonth.from(monday);render(3);}),
            action("Liste",false,()->{week=false;listMode=true;month=YearMonth.from(monday);render(3);})),grid,flow(legend("Visioconférence","#ffe1a9"),legend("Sur place","#e1e5c6")));
        body.getChildren().add(Atelier.columns(List.of(side,main),23,970));
    }
}
