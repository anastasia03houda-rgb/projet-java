package ma.emsi.internova.controller;

import java.util.*;
import ma.emsi.internova.util.PasswordUtil;
import ma.emsi.internova.validation.PasswordValidator;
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

import static ma.emsi.internova.controller.EntrepriseController.*;
import java.nio.file.*;
import javafx.stage.FileChooser;
final class ResponsableController {
String brown="#432514";String requested=""; YearMonth month=YearMonth.now(ZoneId.of("Africa/Casablanca"));
LocalDate today(){return LocalDate.now(ZoneId.of("Africa/Casablanca"));}
String userName(){
 if(db==null)return "Mon espace";
 String n=db.get(8).getFirst().s("prenom").strip();
 if(n.isEmpty())n=mail.split("@")[0].split("[._-]",-1)[0];
 return n.isEmpty()?"Responsable":n.substring(0,1).toUpperCase(Locale.FRANCE)+n.substring(1);
}
void go(int i,String status){requested=status;page=i;load(null);}
StackPane layer=new StackPane();
TextField search=new TextField();
javafx.scene.image.ImageView art(String name,double w){
 var v=new javafx.scene.image.ImageView(getClass().getResource("/responsable/"+name+".png").toExternalForm());
 if(name.startsWith("R11-")&&!name.endsWith("Campus")){
 var src=v.getImage();var dst=new javafx.scene.image.WritableImage((int)src.getWidth(),(int)src.getHeight());
 for(int y=0;y<src.getHeight();y++)for(int x=0;x<src.getWidth();x++){
 var c=src.getPixelReader().getColor(x,y);
 dst.getPixelWriter().setColor(x,y,javafx.scene.paint.Color.web("#f5cd52",Math.min(1,Math.max(0,(c.getGreen()-.27)*2.15))*c.getOpacity()));
 }
 v.setImage(dst);
 }
 v.setPreserveRatio(true);v.setFitWidth(w);return v;
}
void mount(){
 for(String font:List.of("Serif-Regular","Serif-Bold","Serif-Italic","Sans-Regular"))
 javafx.scene.text.Font.loadFont(getClass().getResource("/responsable/Liberation"+font+".ttf").toExternalForm(),16);
 root.getStyleClass().add("resp");root.getStylesheets().add(getClass().getResource("/responsable/espace.css").toExternalForm());
 layer.getChildren().add(ui.scroll);shell.setCenter(layer);root.setCenter(shell);
}
BorderPane shell=new BorderPane();
void pop(Node card,double width,Pos pos){
 closePop();overlay(card,width,pos);}
void overlay(Node card,double width,Pos pos){
 var slot=new ScrollPane(card);slot.setFitToWidth(true);slot.setMaxWidth(width);slot.setMaxHeight(Region.USE_PREF_SIZE);
 slot.prefViewportHeightProperty().bind(javafx.beans.binding.Bindings.min(layer.heightProperty().subtract(70),((Region)card).heightProperty().add(6)));
 slot.setStyle("-fx-background-color:#fffaf4;-fx-padding:8;-fx-effect:dropshadow(gaussian,#23130766,25,0,0,6);");
 var veil=new StackPane(slot);veil.setAlignment(pos);veil.setPadding(new Insets(22));veil.setStyle("-fx-background-color:rgba(30,17,10,.40);");
 veil.setOnMouseClicked(e->{if(e.getTarget()==veil)closePop();});
 veil.setOnKeyPressed(e->{if(e.getCode()==javafx.scene.input.KeyCode.ESCAPE)closePop();});
 layer.getChildren().add(veil);slot.requestFocus();
}
void closePop(){if(layer.getChildren().size()>1)layer.getChildren().removeLast();}
Label big(String s){return ui.ink(s,36,brown,false);}
void nav(){
 var rail=new VBox(5);rail.setStyle("-fx-background-color:linear-gradient(to bottom,#291407,#351c0f 65%,#251308);");
 rail.prefWidthProperty().bind(javafx.beans.binding.Bindings.max(192,javafx.beans.binding.Bindings.min(285,root.widthProperty().multiply(.18))));
 rail.setMinWidth(Region.USE_PREF_SIZE);rail.setMaxWidth(Region.USE_PREF_SIZE);
 var brand=ui.ink("Internova",31,"#ffedd5",false);brand.setStyle(brand.getStyle()+"-fx-font-style:italic;");
 var mark=art("R11-Temple",39);
 var head=ui.line(mark,brand);head.setPadding(new Insets(17,5,12,13));
 var cap=ui.ink("E S P A C E   R E S P O N S A B L E",11,"#ebbd60",true);
 VBox.setMargin(cap,new Insets(5,6,14,14));rail.getChildren().addAll(head,cap);
 int i=0;for(String name:List.of("Accueil","Etudiants","Entreprises","Offres","Candidatures","Affectations","Bilans")){
  int k=i++;var b=ui.action(k==0?name:titles[k],false,()->go(k,""));b.getStyleClass().setAll("button","rail");if(page==k)b.getStyleClass().add("current");
  b.setGraphic(art("R11-"+name,32));b.setMaxWidth(Double.MAX_VALUE);rail.getChildren().add(b);
 }
 var space=new Region();VBox.setVgrow(space,Priority.ALWAYS);
 var campus=art("R11-Campus",280);campus.fitWidthProperty().bind(javafx.beans.binding.Bindings.min(rail.widthProperty(),javafx.beans.binding.Bindings.max(1,root.heightProperty().subtract(485).divide(1.45))));
 var foot=ui.ink(db==null?"":db.get(8).getFirst().s("etablissement"),18,"#ffebcc",false);foot.setGraphic(art("R11-Temple",24));
 rail.setAlignment(Pos.TOP_CENTER);rail.getChildren().addAll(space,campus,foot);VBox.setMargin(foot,new Insets(8,5,17,5));root.setLeft(rail);
 search=new TextField();search.setPromptText("Rechercher un étudiant, une entreprise…");search.setPrefWidth(490);
 search.setOnAction(e->{String t=search.getText().strip();if(t.isEmpty())return;var res=ui.card(ui.title("Résultats"));
 for(int j:new int[]{1,2}){int k=j;for(var r:db.get(k))if(r.s("nom").toLowerCase(Locale.ROOT).contains(t.toLowerCase(Locale.ROOT)))
 res.getChildren().add(ui.action(r.s("nom")+"   ·   "+titles[k],false,()->{page=k;show();if(k==1)parcours(r,0);else partner(r,0);}));}
 if(res.getChildren().size()==1)res.getChildren().add(detail("Aucun résultat"));res.getChildren().add(ui.link("Fermer",this::closePop));pop(res,530,Pos.CENTER);});
 var bell=ui.action("",false,()->go(7,""));bell.setGraphic(ui.symbol("M2 17 Q4 15 4 10 Q4 3 10 3 Q16 3 16 10 Q16 15 18 17 Z M8 20 Q10 22 12 20 M10 3 V1",brown));bell.setAccessibleText("Notifications");
 if(db!=null&&db.get(7).stream().anyMatch(r->r.s("lue").equals("0")))bell.setText("•");
 var account=new MenuButton(userName());account.setGraphic(ui.avatar("",userName(),35));
 var profile=new MenuItem("Mon profil");profile.setOnAction(e->go(8,""));var quit=new MenuItem("Déconnexion");quit.setOnAction(e->logout());
 account.getItems().addAll(profile,quit);
 account.setOnShown(e->{
 for(var item:account.getItems()){
 item.getParentPopup().setStyle("-fx-background-color:#fffaf3;-fx-padding:7;-fx-background-radius:9;-fx-accent:#693819;-fx-focus-color:#693819;-fx-selection-bar:#693819;");
 item.setStyle("-fx-font-family:'Liberation Serif';-fx-font-size:16;-fx-padding:9 21;");
 }
 });
 int yr=today().minusMonths(8).getYear();var tools=ui.line(search,ui.gap(),detail(yr+" – "+(yr+1)),bell,account);
 tools.setPadding(new Insets(10,23,10,23));tools.setStyle("-fx-background-color:#fffaf5;-fx-border-color:#e1c8ab;-fx-border-width:0 0 1 0;");
 shell.setTop(tools);
}
void logout(){
 pop(ui.card(ui.title("Se déconnecter ?"),detail("Vous allez quitter votre espace responsable."),ui.line(ui.action("Annuler",false,this::closePop),ui.action("Se déconnecter",true,()->{if(closed)return;closed=true;db=null;mentors=List.of();body.getChildren().clear();layer.getChildren().clear();exit.run();}))),460,Pos.CENTER);
}






























javafx.scene.paint.Color col(String hex){return javafx.scene.paint.Color.web(hex);}
String[] colors={"#542b18","#b96b1d","#b69b7e","#e5b34c","#7b802d"};
Node plot(int count){
 var pane=new Pane();pane.setPrefSize(320,154);pane.setMinSize(0,140);
 var cv=new javafx.scene.canvas.Canvas();cv.setManaged(false);pane.getChildren().add(cv);
 var last=YearMonth.from(today());int[] values=new int[count];
 for(var r:db.get(5)){if(r.s("date_affectation").length()<7||r.s("statut").equals("ANNULEE"))continue;
 var m=YearMonth.parse(r.s("date_affectation").substring(0,7));for(int i=0;i<count;i++)if(!m.isAfter(last.minusMonths(count-i-1)))values[i]++;}
 Runnable draw=()->{double w=pane.getWidth(),h=pane.getHeight();if(w<100||h<70)return;
 cv.setWidth(w);cv.setHeight(h);var g=cv.getGraphicsContext2D();g.clearRect(0,0,w,h);
 double base=h-25,dx=(w-60)/(count-1),step=Math.max(1,Math.ceil(values[count-1]/4.0)),dy=(base-12)/(4*step);
 g.setTextAlign(javafx.scene.text.TextAlignment.LEFT);g.setFill(col(brown));g.setFont(javafx.scene.text.Font.font(11));
 for(int j=0;j<5;j++){double y=base-j*step*dy;g.setStroke(col("#ecdfcc"));g.strokeLine(30,y,w-13,y);g.fillText(""+(int)(j*step),1,y+4);}
 g.beginPath();g.moveTo(34,base);for(int i=0;i<count;i++)g.lineTo(34+dx*i,base-values[i]*dy);g.lineTo(w-26,base);g.closePath();g.setFill(col("#dca65844"));g.fill();
 g.setTextAlign(javafx.scene.text.TextAlignment.CENTER);g.setStroke(col("#af6116"));g.setLineWidth(2);
 for(int i=0;i<count;i++){double x=34+dx*i,y=base-values[i]*dy;if(i>0)g.strokeLine(x-dx,base-values[i-1]*dy,x,y);
 g.setFill(col("#fffaf1"));g.fillOval(x-3,y-3,6,6);g.strokeOval(x-3,y-3,6,6);g.setFill(col(brown));
 if(count<12||i%2==1)g.fillText(last.minusMonths(count-1-i).format(DateTimeFormatter.ofPattern("MMM",Locale.FRANCE)),x,h-6);}
 };
 pane.widthProperty().addListener(o->draw.run());pane.heightProperty().addListener(o->draw.run());return pane;
}
VBox donut(){
 var totals=new TreeMap<String,Integer>();for(var r:db.get(1))totals.merge(r.s("filiere").isBlank()?"Non précisée":r.s("filiere"),1,Integer::sum);
 var sorted=totals.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).toList();
 int total=db.get(1).size();var ring=new StackPane();var legend=new VBox(8);legend.setMinWidth(0);HBox.setHgrow(legend,Priority.ALWAYS);
 var cv=new javafx.scene.canvas.Canvas(110,110);var g=cv.getGraphicsContext2D();g.setLineWidth(21);double start=90;
 int[] parts=new int[Math.min(5,sorted.size())];
 long[] rests=new long[parts.length];int left=100;
 for(int k=0;k<parts.length;k++){
 long weight=100L*(k==4?sorted.stream().skip(4).mapToInt(Map.Entry::getValue).sum():sorted.get(k).getValue());
 parts[k]=(int)(weight/total);rests[k]=weight%total;left-=parts[k];}
 while(parts.length>0&&left-->0){int best=0;for(int k=1;k<parts.length;k++)if(rests[k]>rests[best])best=k;parts[best]++;rests[best]=-1;}
 for(int j=0;j<Math.min(5,sorted.size());j++){boolean group=j==4&&sorted.size()>5;
 int n=group?sorted.stream().skip(4).mapToInt(Map.Entry::getValue).sum():sorted.get(j).getValue();double arc=n*360.0/total;
 g.setStroke(col(colors[j]));g.strokeArc(12,12,86,86,start,-arc,ArcType.OPEN);start-=arc;
 var l=ui.ink(group?"Autres":sorted.get(j).getKey(),12,brown,false);
 var row=ui.line(new Circle(4,col(colors[j])),l,ui.gap(),new Label(parts[j]+" %"));row.setSpacing(5);legend.getChildren().add(row);}
 ring.getChildren().addAll(cv,ui.title(""+total));if(total==0)legend.getChildren().add(ui.ink("Aucun étudiant inscrit",13,brown,false));
 return ui.card(ui.title("Répartition par filière"),ui.line(ring,legend));
}
VBox agenda(){
 var panel=ui.card(ui.title("Agenda"));
 var caption=ui.ink(month.format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.FRANCE)),15,brown,true);
 var left=ui.action("‹",false,()->{month=month.minusMonths(1);show();});var right=ui.action("›",false,()->{month=month.plusMonths(1);show();});
 panel.getChildren().add(ui.line(left,ui.gap(),caption,ui.gap(),right));
 var dates=new TreeMap<LocalDate,List<String>>();
 for(var r:db.get(3))if(r.s("statut").equals("VALIDEE")&&!r.s("date_limite").isBlank())dates.computeIfAbsent(LocalDate.parse(r.s("date_limite")),k->new ArrayList<>()).add("Clôture · "+r.s("nom"));
 for(var r:db.get(5))if(!r.s("statut").equals("ANNULEE"))for(String key:List.of("date_debut","date_fin"))if(!r.s(key).isBlank())dates.computeIfAbsent(LocalDate.parse(r.s(key)),k->new ArrayList<>()).add((key.equals("date_debut")?"Début":"Fin")+" · "+r.s("nom"));
 var grid=new GridPane();grid.setVgap(3);
 for(int j=0;j<7;j++){var col=new ColumnConstraints();col.setPercentWidth(100.0/7);grid.getColumnConstraints().add(col);grid.add(new StackPane(ui.ink(List.of("L","M","M","J","V","S","D").get(j),11,brown,true)),j,0);}
 for(int d=1;d<=month.lengthOfMonth();d++){var dt=month.atDay(d);int idx=month.atDay(1).getDayOfWeek().getValue()+d-2;var l=new Label(""+d);l.setAlignment(Pos.CENTER);l.setPrefSize(28,25);
 if(dt.equals(today()))l.setStyle("-fx-background-color:#46210d;-fx-background-radius:18;-fx-text-fill:white;");
 var cell=new StackPane(l);if(dates.containsKey(dt)){var dot=new Circle(3,col("#c28a18"));StackPane.setAlignment(dot,Pos.BOTTOM_CENTER);cell.getChildren().add(dot);String desc=String.join("\n",dates.get(dt));Tooltip.install(cell,new Tooltip(desc));cell.setCursor(javafx.scene.Cursor.HAND);cell.setOnMouseClicked(e->ui.alert(desc));}
 grid.add(cell,idx%7,1+idx/7);}
 panel.getChildren().addAll(grid,new Separator(),ui.ink("Prochaines échéances",14,brown,true));
 var next=dates.tailMap(today()).entrySet().stream().limit(2).toList();
 for(var e:next)panel.getChildren().add(ui.line(ui.ink(e.getKey().format(DateTimeFormatter.ofPattern("dd MMM",Locale.FRANCE)),13,brown,true),ui.ink(String.join(" • ",e.getValue()),12,brown,false)));
 if(next.isEmpty())panel.getChildren().add(ui.ink("Aucune échéance prévue.",13,brown,false));return panel;
}
boolean ready(Row r){return r.s("statut").equals("ACCEPTEE")&&r.s("attribue").equals("0");}
boolean active(Row r){return r.s("statut").equals("VALIDEE")&&r.s("date_limite").compareTo(today().toString())>=0;}
void dashboard(){
var actions=ui.line(ui.action("↑  Importer CSV",false,this::imports),ui.action("+  Nouvelle affectation",true,()->assign(null)));
 body.getChildren().add(ui.line(big("Tableau de bord"),ui.gap(),actions));

 var stats=new HBox(8);
 for(int i=1;i<=5;i++){int k=i;var rs=db.get(i).stream().filter(r->k==3?active(r):k!=5||!r.s("statut").equals("ANNULEE")).toList();
var tile=new VBox(2,big(""+rs.size()),detail(i==3?"Offres actives":titles[i]));tile.setAlignment(Pos.CENTER);tile.setMinWidth(0);tile.setPrefWidth(1);HBox.setHgrow(tile,Priority.ALWAYS);tile.setStyle("-fx-border-color:#dabb84;-fx-border-width:0 1 0 0;");


 tile.setCursor(javafx.scene.Cursor.HAND);tile.setOnMouseClicked(e->go(k,k==3?"Actives":k==5?"Hors annulations":""));stats.getChildren().add(tile);}
 var range=new ComboBox<Integer>();range.getItems().addAll(3,6,12);range.setValue(6);range.setMinWidth(101);range.setConverter(new javafx.util.StringConverter<Integer>(){public String toString(Integer n){return n+" mois";}public Integer fromString(String s){return 6;}});
 var chart=ui.card(ui.line(ui.title("Évolution des affectations"),ui.gap(),range),plot(6));range.setOnAction(e->chart.getChildren().set(1,plot(range.getValue())));
 var todo=ui.card(ui.title("À traiter"));int j=0;
 for(int k:new int[]{3,4,6}){String status=k==3?"En attente":k==4?"À affecter":"À relire";
 long n=db.get(k).stream().filter(r->k==4?ready(r):r.s("statut").equals(k==3?"EN_ATTENTE":"A_RELIRE")).count();
 var num=ui.ink(""+n,16,"white",true);num.setStyle(num.getStyle()+"-fx-background-color:"+List.of("#995515","#737328","#85603b").get(j++)+";-fx-padding:6 12;-fx-background-radius:6;");
 var row=ui.line(num,ui.ink(k==3?"Offres à valider":k==4?"Étudiants à affecter":"Bilans à relire",14,brown,true),ui.gap(),ui.link(k==3?"Examiner →":k==4?"Affecter →":"Consulter →",()->go(k,status)));row.setCursor(javafx.scene.Cursor.HAND);row.setOnMouseClicked(e->{if(!root.isDisabled())go(k,status);});todo.getChildren().add(row);}
 var activity=ui.card(ui.title("Dernières activités"));
 record Event(String date,Row row,int tab){}
 var events=new ArrayList<Event>();for(int k:new int[]{4,5,6})for(var r:db.get(k))events.add(new Event(r.s(k==4?"date_candidature":k==5?"date_affectation":"depot"),r,k));
 events.stream().sorted(Comparator.comparing(Event::date).reversed()).limit(3).forEach(ev->{var r=ev.row();var names=new VBox(2,ui.ink(r.s("nom"),13,brown,true),ui.ink(ev.tab()==4?"Candidature déposée":ev.tab()==5?"Affectation enregistrée":"Bilan déposé",12,brown,false));names.setMinWidth(0);
 var row=ui.line(ui.avatar("",r.s("nom"),32),names,ui.gap(),ui.link(ev.date().length()<10?"Voir":LocalDate.parse(ev.date().substring(0,10)).format(DateTimeFormatter.ofPattern("dd MMM",Locale.FRANCE)),()->go(ev.tab(),"")));activity.getChildren().add(row);});
 if(events.isEmpty())activity.getChildren().add(new Label("Aucune activité enregistrée."));
var photo=art("R01-Entretien",640);photo.fitWidthProperty().bind(body.widthProperty().subtract(70).multiply(.51));
 todo.setSpacing(21);todo.setAlignment(Pos.CENTER_LEFT);
 var todoWrap=Atelier.columns(List.of(todo,new StackPane(photo)),48,820);
 var split=ui.action("Par filière",false,()->pop(donut(),540,Pos.CENTER));((HBox)chart.getChildren().getFirst()).getChildren().add(1,split);
 var deadlines=agenda();deadlines.getChildren().remove(0,5);deadlines.getChildren().add(0,ui.line(ui.title("Prochaines échéances"),ui.gap(),ui.link("Agenda →",()->pop(agenda(),520,Pos.CENTER))));
 deadlines.setSpacing(18);body.getChildren().addAll(todoWrap,stats,Atelier.columns(List.of(chart,deadlines),56,810),activity);
}
final EntrepriseController ui=new EntrepriseController();
final BorderPane root=ui.root;
final VBox body=ui.body;
final String[] titles={"Tableau de bord","Étudiants","Entreprises","Offres","Candidatures","Affectations","Bilans","Notifications","Mon profil"};
final String[] sql={"",
"SELECT e.id,e.prenom,e.nom patronyme,e.telephone,e.cv,e.photo,CASE WHEN EXISTS(SELECT 1 FROM affectations af JOIN candidatures ca ON ca.id=af.candidature_id WHERE ca.etudiant_id=e.id AND af.statut IN ('CONFIRMEE','EN_COURS')) THEN 'Affecté' WHEN EXISTS(SELECT 1 FROM candidatures ca WHERE ca.etudiant_id=e.id) THEN 'Candidat' ELSE 'Inscrit' END situation,u.date_creation,concat(e.prenom,' ',e.nom) nom,u.email,e.ecole,e.filiere,e.niveau,e.ville FROM etudiants e JOIN utilisateurs u ON u.id=e.utilisateur_id ORDER BY e.nom",
"SELECT e.id,e.description,e.logo,u.email,u.date_creation,e.raison_sociale nom,e.secteur,e.ville,e.telephone,e.adresse,e.site_web FROM entreprises e JOIN utilisateurs u ON u.id=e.utilisateur_id ORDER BY nom",
"SELECT o.id,(SELECT GROUP_CONCAT(co.nom ORDER BY co.nom SEPARATOR ' · ') FROM offre_competences oc JOIN competences co ON co.id=oc.competence_id WHERE oc.offre_id=o.id) competences,o.entreprise_id eid,o.secteur,o.date_debut,o.date_fin,o.type_stage,o.mode_travail,o.remuneration,e.site_web,o.date_creation,o.titre nom,e.raison_sociale entreprise,o.ville,o.date_limite,o.statut,o.description,o.nombre_places FROM offres o JOIN entreprises e ON e.id=o.entreprise_id ORDER BY o.statut,o.id DESC",
"SELECT c.id,(SELECT GROUP_CONCAT(CONCAT(DATE_FORMAT(h.date_changement,'%d/%m/%Y'),'  ·  ',h.nouveau_statut) ORDER BY h.date_changement SEPARATOR '   →   ') FROM historique_candidatures h WHERE h.candidature_id=c.id) historique,o.date_debut,o.date_fin,c.lettre_motivation,c.cv,e.id eid,u.email,s.ecole,s.filiere,c.etudiant_id sid,(SELECT COUNT(*) FROM affectations af JOIN candidatures ca ON ca.id=af.candidature_id WHERE (ca.etudiant_id=c.etudiant_id AND af.statut IN ('CONFIRMEE','EN_COURS')) OR (ca.id=c.id AND af.statut<>'ANNULEE')) attribue,concat(s.prenom,' ',s.nom) nom,o.titre offre,e.raison_sociale entreprise,c.statut,c.date_candidature FROM candidatures c JOIN etudiants s ON s.id=c.etudiant_id JOIN utilisateurs u ON u.id=s.utilisateur_id JOIN offres o ON o.id=c.offre_id JOIN entreprises e ON e.id=o.entreprise_id ORDER BY c.date_candidature DESC",
"SELECT a.id,s.id sid,e.id eid,o.date_debut,o.date_fin,concat(s.prenom,' ',s.nom) nom,o.titre offre,e.raison_sociale entreprise,a.statut,a.date_affectation FROM affectations a JOIN candidatures c ON c.id=a.candidature_id JOIN etudiants s ON s.id=c.etudiant_id JOIN offres o ON o.id=c.offre_id JOIN entreprises e ON e.id=o.entreprise_id ORDER BY a.id DESC",
"SELECT b.id,s.id sid,a.id aid,concat(s.prenom,' ',s.nom) nom,b.fichier,b.depot,b.statut,o.titre offre,e.raison_sociale entreprise FROM internova_bilans b JOIN affectations a ON a.id=b.affectation_id JOIN candidatures c ON c.id=a.candidature_id JOIN etudiants s ON s.id=c.etudiant_id JOIN offres o ON o.id=c.offre_id JOIN entreprises e ON e.id=o.entreprise_id ORDER BY b.id DESC",
"SELECT id,titre nom,message,date_creation,lue FROM notifications WHERE utilisateur_id=? ORDER BY id DESC",
"SELECT u.email,u.role,r.* FROM utilisateurs u JOIN responsables r ON r.utilisateur_id=u.id WHERE u.id=?"};
String mail;Runnable exit;int page;boolean closed;List<List<Row>> db;
interface Work{void run(Connection c,String uid,String rid)throws Exception;}
BorderPane open(String email,Runnable out){
 mail=email;exit=out;root.getStylesheets().add(getClass().getResource("/css/entreprise.css").toExternalForm());
 root.getStyleClass().add("company");body.getStyleClass().add("paper");ui.scroll.setFitToWidth(true);mount();nav();load(null);return root;
}
void enrich(Connection c,List<List<Row>> out,String rid)throws Exception{
 if(rows(c,"SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='internova_suivi_responsable'").isEmpty()){out.add(List.of());return;}
 out.add(rows(c,"SELECT r.id,CONCAT(r.prenom,' ',r.nom) nom,r.etablissement FROM responsables r JOIN utilisateurs u ON u.id=r.utilisateur_id JOIN responsables me ON me.id=? WHERE r.etablissement=me.etablissement AND u.actif=1 AND u.role='RESPONSABLE' ORDER BY nom",rid));
 var index=new HashMap<String,Row>();for(var r:out.get(5))index.put(r.s("id"),r);
 for(var m:rows(c,"SELECT affectation_id,debut date_debut,fin date_fin,encadrant_id,revision FROM internova_suivi_responsable")){
 var stage=index.get(m.s("affectation_id"));if(stage!=null)stage.putAll(m);}
}
void load(Work work){load(work,true);}
void load(Work work,boolean refreshAfter){
 root.setDisable(true);
 var task=new javafx.concurrent.Task<List<List<Row>>>(){
 protected List<List<Row>> call()throws Exception{
 try(var c=DatabaseConnection.getConnection()){
 c.setAutoCommit(false);
 try{
 var users=rows(c,"SELECT u.id uid,r.id rid FROM utilisateurs u JOIN responsables r ON r.utilisateur_id=u.id WHERE u.email=? AND u.actif=1 AND u.role='RESPONSABLE' FOR UPDATE",mail);
 if(users.size()!=1)throw new SQLException("Profil responsable actif introuvable.");
 var u=users.getFirst();String uid=u.s("uid");
 if(work!=null)work.run(c,uid,u.s("rid"));if(!refreshAfter){c.commit();return null;}
 var out=new ArrayList<List<Row>>();out.add(List.of());
 boolean docs=!rows(c,"SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='internova_bilans'").isEmpty();
 for(int i=1;i<sql.length;i++)out.add(i==6&&!docs?List.of():i>=7?rows(c,sql[i],uid):rows(c,sql[i]));
 enrich(c,out,u.s("rid"));c.commit();return out;
 }catch(Exception e){c.rollback();throw e;}
 }}};
 task.setOnSucceeded(e->{if(!closed){root.setDisable(false);if(refreshAfter){db=task.getValue();mentors=db.get(9);show();}}});
 task.setOnFailed(e->{root.setDisable(false);if(!closed){ui.alert("Opération impossible. "+task.getException().getMessage());if(db==null){closed=true;exit.run();}}});
 new Thread(task).start();
}
String label(String v){return switch(v){case "CONFIRMEE"->"Confirmée";case "EN_COURS"->"En cours";case "TERMINEE"->"Terminée";case "ANNULEE"->"Annulée";case "A_RELIRE"->"À relire";default->ui.status(v);};}
String display(Row r,String k){return r.s(k).isBlank()?"Non renseigné":r.s(k);}
Label badge(String s){
 var l=detail(label(s));String bg=switch(s){
 case "VALIDEE","ACCEPTEE","EN_COURS","ENTRETIEN"->"#e2e8cc";
 case "REFUSEE","ANNULEE","REJETEE"->"#efdbcf";
 case "TERMINEE","PRESELECTIONNEE"->"#eae0d5";
 default->"#ffe6ba";};
 l.setStyle("-fx-background-color:"+bg+";-fx-background-radius:18;-fx-padding:4 10;-fx-text-fill:#482a19;-fx-font-weight:bold;");
 return l;
}
Label detail(String s){var l=ui.ink(s,13,brown,false);l.setWrapText(true);l.setMinWidth(0);return l;}
void catalogue(){
 var data=db.get(3);var shown=new ArrayList<Row>();var filters=new ArrayList<ComboBox<String>>();
 var keys=List.of("statut","entreprise","secteur","ville","type_stage","mode_travail");
 for(String key:keys){
 var f=new ComboBox<String>();f.getItems().add(switch(key){case "statut"->"Tous statuts";case "entreprise"->"Entreprises";case "secteur"->"Secteurs";case "ville"->"Villes";case "mode_travail"->"Modes de travail";default->"Types de stage";});
 data.stream().map(r->key.equals("statut")?label(r.s(key)):r.s(key)).filter(x->!x.isBlank()).distinct().sorted().forEach(f.getItems()::add);
 if(key.equals("statut")){f.getItems().add("Actives");if(!f.getItems().contains("En attente"))f.getItems().add("En attente");}
 f.getSelectionModel().selectFirst();filters.add(f);}
 var status=filters.getFirst();status.setValue(requested.isBlank()?"En attente":requested);requested="";
 var q=new TextField();q.setPromptText("Entreprise ou intitulé");q.setPrefWidth(255);
 var result=new VBox(18);var tabs=ui.flow();tabs.setPrefWrapLength(710);int[] pos={0};Runnable[] draw=new Runnable[1];
 draw[0]=()->{
 result.getChildren().clear();shown.clear();
 outer:for(var r:data){
 if(!(r.s("nom")+" "+r.s("entreprise")).toLowerCase(Locale.ROOT).contains(q.getText().strip().toLowerCase(Locale.ROOT)))continue;
 for(int j=0;j<keys.size();j++){var f=filters.get(j);if(f.getSelectionModel().getSelectedIndex()<=0)continue;
 if(j==0?!(f.getValue().equals("Actives")?active(r):label(r.s("statut")).equals(f.getValue())):!r.s(keys.get(j)).equals(f.getValue()))continue outer;}
 shown.add(r);}
 boolean pending=status.getValue().equals("En attente");
 tabs.getChildren().setAll(ui.action("À examiner   "+data.stream().filter(r->r.s("statut").equals("EN_ATTENTE")).count(),pending,()->status.setValue("En attente")),ui.action("Toutes les offres   "+data.size(),!pending,()->status.getSelectionModel().selectFirst()),ui.link("Décisions",this::decisions),ui.action("Filtres",false,()->filterPanel(filters)),ui.action("Actualiser",false,()->{requested=status.getSelectionModel().getSelectedIndex()==0?"Tous statuts":status.getValue();load(null);}),ui.action("•••",false,()->offerMenu(shown)));
 if(shown.isEmpty()){result.getChildren().add(ui.card(ui.title("Aucune offre pour cette sélection"),ui.link("Tout afficher",()->{q.clear();filters.forEach(f->f.getSelectionModel().selectFirst());})));return;}
 int idx=Math.min(pos[0],shown.size()-1),size=pending?2:5,first=idx/size*size;
 var tiles=new ArrayList<Node>();
 for(int j=first;j<Math.min(first+size,shown.size());j++){
 int k=j;var r=shown.get(j);var b=ui.action("",false,()->{if(pending){pos[0]=k;draw[0].run();}else pop(offerSheet(r),950,Pos.CENTER);});
 b.setMaxWidth(Double.MAX_VALUE);b.setMinWidth(0);b.setAccessibleText(r.s("nom"));
 var line=ui.line(ui.avatar("",r.s("entreprise"),48),new VBox(5,ui.title(r.s("nom")),detail(r.s("entreprise")+" · "+r.s("ville"))),ui.gap());
 if(!pending)line.getChildren().addAll(detail(r.s("type_stage")),badge(r.s("statut")),heading("›"));
 line.prefWidthProperty().bind(b.widthProperty().subtract(50));b.setGraphic(line);
 b.setStyle("-fx-padding:15;-fx-border-radius:10;-fx-background-radius:10;-fx-background-color:"+(pending&&idx==j?"#ffedce;-fx-border-color:#db982a":"#fffcf6;-fx-border-color:#ead9c4")+";");tiles.add(b);}
 result.getChildren().add(mosaic(tiles,pending?2:1));
 var prev=ui.action("‹",false,()->{pos[0]=pending?idx-1:first-size;draw[0].run();});prev.setDisable(idx==0);
 var next=ui.action(pending?"Offre suivante  →":"›",false,()->{pos[0]=pending?idx+1:first+size;draw[0].run();});next.setDisable(pending?idx+1>=shown.size():first+size>=shown.size());
 if(pending)result.getChildren().add(offerSheet(shown.get(idx)));
 result.getChildren().add(ui.line(prev,detail((pending?""+(idx+1):(first+1)+" – "+Math.min(first+size,shown.size()))+" sur "+shown.size()),next));};
 Runnable reset=()->{pos[0]=0;draw[0].run();};
 for(var f:filters)f.valueProperty().addListener(o->reset.run());
 q.textProperty().addListener(o->reset.run());body.getChildren().addAll(ui.line(tabs,ui.gap(),q),new Separator(),result);reset.run();
}
void directory(){
 var data=db.get(1);
 var q=new TextField();q.setPromptText("Nom, école ou e-mail");q.setPrefWidth(235);
 var keys=List.of("filiere","niveau","ville","situation");
 var filters=new ArrayList<ComboBox<String>>();
 var tools=ui.flow(q);
 for(String key:keys){
  var f=new ComboBox<String>();f.setPrefWidth(136);
  f.getItems().add(switch(key){case "filiere"->"Filières";case "niveau"->"Niveaux";case "ville"->"Villes";case "secteur"->"Secteurs";case "entreprise"->"Entreprise";case "type_stage"->"Type de stage";case "mode_travail"->"Mode de travail";default->"Statuts";});
  data.stream().map(r->key.equals("statut")?label(r.s(key)):r.s(key)).filter(v->!v.isBlank()).distinct().sorted().forEach(f.getItems()::add);
  if(key.equals("statut")){if(!f.getItems().contains("En attente"))f.getItems().add("En attente");f.getItems().add("Actives");if(!requested.isBlank()&&!f.getItems().contains(requested))f.getItems().add(requested);}
  f.setValue(key.equals("statut")&&!requested.isBlank()?requested:f.getItems().getFirst());
  tools.getChildren().add(f);filters.add(f);
 }
 requested="";
 var visible=new ArrayList<Row>();var list=new VBox(9);var panel=new VBox(8);
 var heading=ui.title("");var offset=new int[]{0};
 var top=ui.flow(heading,ui.action("Exporter CSV",false,()->export(visible)),ui.action("Actualiser",false,()->load(null)));
 top.getChildren().add(ui.action("Importer CSV",true,this::imports));
 Runnable[] render=new Runnable[1];
 render[0]=()->{
  list.getChildren().clear();panel.getChildren().clear();visible.clear();
  outer:for(var r:data){
   if(!r.values().toString().toLowerCase(Locale.ROOT).contains(q.getText().strip().toLowerCase(Locale.ROOT)))continue;
   for(int i=0;i<keys.size();i++){
    var f=filters.get(i);if(f.getSelectionModel().getSelectedIndex()<=0)continue;
    String k=keys.get(i),v=f.getValue();
    if(v.equals("Sans affectation")){if(r.s(k).equals("Affecté"))continue outer;continue;}if(k.equals("statut")?!(v.equals("Actives")?active(r):v.equals(label(r.s(k)))):!v.equals(r.s(k)))continue outer;
   }
   visible.add(r);
  }
  heading.setText("Répertoire des étudiants"+" ("+visible.size()+")");
  if(visible.isEmpty()){list.getChildren().add(detail("Aucun résultat. Vérifiez les filtres."));return;}
  int size=6;
  var group=new ToggleGroup();
  list.getChildren().add(directoryLine(null));
  for(var r:visible.subList(offset[0],Math.min(offset[0]+size,visible.size()))){
   var b=new ToggleButton();b.setToggleGroup(group);b.setMaxWidth(Double.MAX_VALUE);b.setMinWidth(0);b.setAlignment(Pos.CENTER_LEFT);
   var entry=directoryLine(r);
   entry.prefWidthProperty().bind(b.widthProperty().subtract(22));b.setGraphic(entry);b.setAccessibleText(r.s("nom"));
   Runnable paint=()->b.setStyle("-fx-padding:7;-fx-background-radius:7;-fx-background-color:"+(b.isSelected()?"#fae8c8":b.isHover()?"#faf0df":"#fffaf3")+";");
   b.selectedProperty().addListener(o->paint.run());b.hoverProperty().addListener(o->paint.run());paint.run();
   b.setOnAction(e->{b.setSelected(true);panel.getChildren().setAll(studentSheet(r));});
   list.getChildren().add(b);if(group.getToggles().size()==1)b.fire();
  }
  var prev=ui.action("‹",false,()->{offset[0]-=size;render[0].run();});prev.setDisable(offset[0]==0);
  var next=ui.action("›",false,()->{offset[0]+=size;render[0].run();});next.setDisable(offset[0]+size>=visible.size());
  list.getChildren().add(ui.flow(prev,detail((offset[0]+1)+" – "+Math.min(visible.size(),offset[0]+size)+" sur "+visible.size()),next));
 };
 Runnable reset=()->{offset[0]=0;render[0].run();};
 filters.forEach(f->f.setOnAction(e->reset.run()));q.textProperty().addListener(o->reset.run());
 tools.getChildren().add(ui.action("Réinitialiser",false,()->{q.clear();filters.forEach(f->f.getSelectionModel().selectFirst());reset.run();}));
 {
 var situation=filters.getLast();top.getChildren().addAll(ui.link("Tous",()->situation.getSelectionModel().selectFirst()),ui.link("Sans affectation",()->situation.setValue("Sans affectation")),ui.link("Affectés",()->situation.setValue("Affecté")));situation.getItems().add("Sans affectation");if(!situation.getItems().contains("Affecté"))situation.getItems().add("Affecté");
 body.getChildren().addAll(top,tools,Atelier.columns(List.of(ui.card(list),panel),63,915));
 }
 reset.run();
}
GridPane directoryLine(Row r){
 var grid=new GridPane();grid.setAlignment(Pos.CENTER_LEFT);grid.setMinWidth(0);
 for(int w:new int[]{39,24,17,20}){var c=new ColumnConstraints();c.setPercentWidth(w);grid.getColumnConstraints().add(c);}
 String[] names={"Étudiant","Filière","Ville","Statut"},keys={"nom","filiere","ville","situation"};
 for(int i=0;i<4;i++){
  Node n=r==null?ui.ink(names[i],12,brown,true):i==0?ui.line(ui.avatar(r.s("photo"),r.s("nom"),48),new VBox(2,ui.ink(r.s("nom"),13,brown,true),ui.ink(r.s("niveau"),11,brown,false))):detail(r.s(keys[i]));
  grid.add(n,i,0);
 }
 return grid;
}
VBox studentSheet(Row r){
 var v=ui.card(ui.line(ui.avatar(r.s("photo"),r.s("nom"),86),new VBox(4,ui.title(r.s("nom")),detail(r.s("situation")))),new Separator(),detail(r.s("email")),detail("Ville · "+display(r,"ville")),new Separator(),ui.title("Informations académiques"),detail(display(r,"ecole")),detail(display(r,"filiere")+" · "+display(r,"niveau")),ui.flow(ui.action("Modifier la fiche",true,()->edit(r,1))),new Separator(),ui.title("Parcours de stage"));
 v.getChildren().add(ui.action("Voir le parcours →",false,()->parcours(r,0)));if(!r.s("cv").isBlank())v.getChildren().add(ui.action("Voir le CV",false,()->ui.openCV(r)));var apps=db.get(4).stream().filter(a->a.s("sid").equals(r.s("id"))).toList();
 v.getChildren().add(detail("Candidatures · "+apps.size()));
 for(var a:apps)v.getChildren().add(detail(a.s("offre")+" · "+a.s("entreprise")+" · "+label(a.s("statut"))));
 return v;
}
VBox offerSheet(Row r){
 var v=ui.card(ui.line(ui.avatar("",r.s("entreprise"),46),new VBox(4,ui.title(r.s("nom")),detail(r.s("entreprise")+" · "+r.s("ville")))),offerActions(r),new Separator(),ui.flow(heading(r.s("type_stage")+"   ·   "),detail(r.s("mode_travail").replace("_"," ")+"   ·   "),detail(display(r,"remuneration")+(r.s("remuneration").isBlank()?"":" MAD"))),detail("Du "+day(r.s("date_debut"))+" au "+day(r.s("date_fin"))),new Separator());
 v.setSpacing(18);v.getChildren().add(Atelier.columns(List.of(new VBox(10,ui.title("Missions"),detail(display(r,"description")),new Separator(),ui.title("Compétences"),detail(display(r,"competences"))),new VBox(10,ui.title("Entreprise"),detail(r.s("entreprise")),detail(display(r,"secteur")),detail(display(r,"site_web")),ui.link("Voir la fiche →",()->db.get(2).stream().filter(x->x.s("id").equals(r.s("eid"))).findFirst().ifPresent(x->partner(x,0))),new Separator(),detail("Places · "+display(r,"nombre_places")),detail("Date limite · "+day(r.s("date_limite"))))),54,510));
 return v;
}
void parcours(Row s,int t){
 var v=ui.card(ui.line(big("Parcours complet"),ui.gap(),ui.action("×",false,this::closePop)),ui.line(ui.avatar(s.s("photo"),s.s("nom"),70),new VBox(6,ui.title(s.s("nom")),detail(s.s("filiere")+" · "+s.s("niveau")))));
 var tabs=ui.flow();int i=0;for(String name:List.of("Candidatures","Stage","Bilans")){int k=i++;tabs.getChildren().add(ui.action(name,k==t,()->parcours(s,k)));}
 v.getChildren().addAll(tabs,new Separator());int n=0;
 for(var r:db.get(4+t))if(r.s("sid").equals(s.s("id"))){
 n++;v.getChildren().addAll(ui.title(r.s("offre")),detail(r.s("entreprise")),badge(r.s("statut")),detail(t==0?day(r.s("date_candidature")):t==1?r.s("date_debut")+" — "+r.s("date_fin"):r.s("fichier")),t==0?ui.action("Voir la candidature  →",true,()->dossier(r)):actions(r,4+t),new Separator());}
 if(n==0)v.getChildren().add(detail("Aucun élément dans cette rubrique."));pop(v,700,Pos.CENTER_RIGHT);
}
void dossier(Row r){
 var v=ui.card(ui.line(big("Dossier de candidature"),ui.gap(),ui.action("Fermer",false,this::closePop)),ui.title(r.s("nom")),detail(r.s("ecole")+" · "+r.s("filiere")),detail(r.s("offre")+" · "+r.s("entreprise")),badge(r.s("statut")),new Separator(),ui.title("Dépôt   ·   "+day(r.s("date_candidature"))),detail(r.s("historique")),ui.title("Motivation"),detail(display(r,"lettre_motivation")),ui.title("Documents"),r.s("cv").isBlank()?detail("Aucun CV transmis"):ui.action("Consulter le CV",false,()->ui.openCV(r)),actions(r,4));pop(v,840,Pos.CENTER);
}
String partnerImage(Row r){
 String n=r.s("nom").toLowerCase(Locale.ROOT);
 for(String key:List.of("Atlas","Dune","Nexora","Oasis","Arganis","Cedre"))if(n.startsWith(key.toLowerCase(Locale.ROOT))||key.equals("Cedre")&&n.startsWith("cèdre"))return key;
 return "";
}
Node facade(Row r,boolean wide){
 String key=partnerImage(r);if(key.isBlank())return ui.avatar(r.s("logo"),r.s("nom"),82);
 var box=new StackPane();var img=art(wide&&key.equals("Atlas")?"R06-Facade":"R05-"+key,300);
 img.setManaged(false);box.getChildren().add(img);box.setMinWidth(0);box.setPrefWidth(wide?700:320);
 img.fitWidthProperty().bind(box.widthProperty());box.prefHeightProperty().bind(box.widthProperty().multiply(img.getImage().getHeight()/img.getImage().getWidth()));
 box.setMinHeight(Region.USE_PREF_SIZE);box.widthProperty().addListener(o->box.requestLayout());return box;
}
void partner(Row r,int t){
 closePop();var back=new ArrayList<Node>(body.getChildren());body.getChildren().clear();ui.scroll.setVvalue(0);
 var tabs=ui.flow();var panel=ui.card();var list=new VBox(12);var offers=db.get(3).stream().filter(a->a.s("eid").equals(r.s("id"))).toList();
 body.getChildren().addAll(ui.line(ui.link("←   Entreprises partenaires",()->body.getChildren().setAll(back)),ui.gap(),ui.action("Modifier la fiche",false,()->edit(r,2))),ui.card(Atelier.columns(List.of(new VBox(12,ui.avatar(r.s("logo"),r.s("nom"),62),big(r.s("nom")),detail(r.s("secteur")+" · "+r.s("ville")),detail(offers.stream().filter(this::active).count()+" offres actives")),facade(r,true)),39,680)),tabs,panel);
 int i=0;var buttons=new ArrayList<Button>();
 for(String name:List.of("Présentation","Offres  ("+offers.size()+")","Stagiaires","Historique")){
 int j=i++;var b=ui.action(name,false,()->{
 for(var x:buttons)x.setStyle("-fx-border-color:transparent transparent "+(buttons.indexOf(x)==j?"#ce8914":"#e3d3bb")+" transparent;-fx-border-width:0 0 3 0;-fx-padding:12 22;");
 list.getChildren().clear();panel.getChildren().setAll(list);
 if(j==0){list.getChildren().add(Atelier.columns(List.of(new VBox(13,big("À propos"),detail(display(r,"description")),detail(display(r,"adresse")),detail(display(r,"telephone")),detail(display(r,"site_web"))),new VBox(14,ui.title("Contact recrutement"),detail(display(r,"email")),ui.action("Voir les stagiaires  →",false,()->buttons.get(2).fire()),ui.link("Consulter l’historique  →",()->buttons.get(3).fire()))),55,680));return;}
 if(j==1)for(var a:offers)list.getChildren().add(ui.line(heading(a.s("nom")),ui.gap(),detail(a.s("ville")),detail(a.s("type_stage")),detail(day(a.s("date_limite"))),badge(a.s("statut")),ui.link("Voir →",()->preview(a))));
 if(j==2)for(var a:db.get(5))if(a.s("eid").equals(r.s("id")))list.getChildren().add(ui.line(heading(a.s("nom")),detail(a.s("offre")),ui.gap(),detail(a.s("date_debut")+" — "+a.s("date_fin")),badge(a.s("statut")),ui.link("Gérer →",()->manage(a))));
 if(j==3)for(var a:db.get(4))if(a.s("eid").equals(r.s("id")))list.getChildren().add(ui.line(detail(day(a.s("date_candidature"))),heading("Candidature déposée"),detail(a.s("nom")+" · "+a.s("offre")),ui.gap(),ui.link("Voir →",()->dossier(a))));
 if(list.getChildren().isEmpty())list.getChildren().add(detail("Aucun résultat."));
 });buttons.add(b);tabs.getChildren().add(b);}
 buttons.get(t).fire();
}
List<Row> mentors=List.of();
class PeriodForm{
 DatePicker from,to;ComboBox<String> supervisor=new ComboBox<>();VBox pane=new VBox(10);
 PeriodForm(Row row){
 from=new DatePicker();to=new DatePicker();from.setEditable(false);to.setEditable(false);
 for(Row m:mentors)supervisor.getItems().add(m.s("nom")+"  ·  "+m.s("etablissement")+"  #"+m.s("id"));
 supervisor.setPromptText("Choisir un encadrant pédagogique");supervisor.setMaxWidth(Double.MAX_VALUE);
 pane.getChildren().addAll(ui.flow(new VBox(5,detail("Date de début"),from),new VBox(5,detail("Date de fin"),to)),detail("Encadrant pédagogique"),supervisor);
 if(mentors.isEmpty()){pane.setDisable(true);pane.getChildren().add(detail("Dates de l’offre · suivi individuel non configuré"));}
 select(row);
 }
 void select(Row row){
 from.setValue(row==null?null:parsed(row.s("date_debut")));to.setValue(row==null?null:parsed(row.s("date_fin")));supervisor.getSelectionModel().clearSelection();
 if(row!=null)for(int i=0;i<mentors.size();i++)if(mentors.get(i).s("id").equals(row.s("encadrant_id")))supervisor.getSelectionModel().select(i);
 }
 Work write(Row row,boolean create){
 if(mentors.isEmpty())return (c,u,rid)->{};
 LocalDate a=from.getValue(),b=to.getValue();int i=supervisor.getSelectionModel().getSelectedIndex();
 if(a==null||b==null||a.isAfter(b)||i<0){ui.alert("Vérifiez les dates et l’encadrant.");return null;}
 String mentor=mentors.get(i).s("id");
 return (c,u,rid)->{
 var stage=rows(c,"SELECT id,statut FROM affectations WHERE "+(create?"candidature_id":"id")+"=? FOR UPDATE",row.s("id")).getFirst();
 if(!Set.of("EN_COURS","CONFIRMEE").contains(stage.s("statut")))throw new SQLException("Stage non modifiable.");
 if(rows(c,"SELECT r.id FROM responsables r JOIN utilisateurs u ON r.utilisateur_id=u.id JOIN responsables me ON me.id=? WHERE r.id=? AND u.actif=1 AND u.role='RESPONSABLE' AND r.etablissement=me.etablissement FOR UPDATE",rid,mentor).isEmpty())throw new SQLException("Encadrant indisponible.");
 String id=stage.s("id");
 if(create||row.s("revision").isBlank()){
 if(create&&!rows(c,"SELECT 1 FROM internova_suivi_responsable WHERE affectation_id=?",id).isEmpty())save(c,"UPDATE internova_suivi_responsable SET debut=?,fin=?,encadrant_id=?,revision=revision+1 WHERE affectation_id=?",a,b,mentor,id);
 else save(c,"INSERT INTO internova_suivi_responsable(debut,fin,encadrant_id,affectation_id) VALUES(?,?,?,?)",a,b,mentor,id);
 }else save(c,"UPDATE internova_suivi_responsable SET debut=?,fin=?,encadrant_id=?,revision=revision+1 WHERE affectation_id=? AND revision=?",a,b,mentor,id,row.s("revision"));
 };
 }
}
void manage(Row r){
 var form=new PeriodForm(r);var box=ui.card(ui.line(big("Gérer l’affectation"),ui.gap(),ui.action("Fermer",false,this::closePop)),ui.title(r.s("nom")),detail(r.s("offre")+" · "+r.s("entreprise")),new Separator(),form.pane,actions(r,5));
 if(!mentors.isEmpty()&&Set.of("CONFIRMEE","EN_COURS").contains(r.s("statut")))box.getChildren().add(ui.action("Enregistrer",true,()->{var op=form.write(r,false);if(op!=null)load(op);}));
 else form.pane.setDisable(true);
 for(var b:db.get(6))if(b.s("aid").equals(r.s("id")))box.getChildren().add(ui.line(detail(b.s("fichier")),actions(b,6)));
 pop(box,760,Pos.CENTER);
}
void preview(Row r){
 var sheet=offerSheet(r);sheet.getChildren().remove(1);
 pop(ui.card(ui.line(big("Aperçu étudiant"),ui.gap(),ui.action("Retour",false,this::closePop)),sheet),950,Pos.CENTER);
}
void decision(Row r,int k){
 String title=List.of("Demander une correction","Refuser cette offre ?","Valider cette offre ?").get(k);
 var msg=new TextArea();msg.setPromptText(k==0?"Message à l’entreprise":"Motif du refus");msg.setWrapText(true);msg.setPrefRowCount(4);
 var box=ui.card(ui.title(title),detail(r.s("nom")+" · "+r.s("entreprise")));
 if(k!=2)box.getChildren().add(msg);else box.getChildren().add(detail("L’offre sera visible par les étudiants si elle est encore ouverte."));
 box.getChildren().add(ui.line(ui.action("Annuler",false,this::closePop),ui.action(List.of("Envoyer la demande","Confirmer le refus","Valider l’offre").get(k),true,()->{
 String text=msg.getText().strip();if(k!=2&&(text.isBlank()||text.length()>500)){ui.alert("Saisissez un motif de 1 à 500 caractères.");return;}
 load((c,u,rid)->{
 String id=r.s("id");var locked=rows(c,"SELECT titre,description,date_limite FROM offres WHERE id=? AND statut='EN_ATTENTE' FOR UPDATE",id);
 if(locked.isEmpty()||!locked.getFirst().s("titre").equals(r.s("nom"))||!locked.getFirst().s("description").equals(r.s("description")))throw new SQLException("Offre modifiée. Actualisez.");
 if(k==2&&locked.getFirst().s("date_limite").compareTo(today().toString())<0)throw new SQLException("Échéance dépassée.");
 if(k!=0)save(c,"UPDATE offres SET statut=?,responsable_id=? WHERE id=? AND statut='EN_ATTENTE'",k==1?"REFUSEE":"VALIDEE",rid,id);
 String action=List.of("Correction demandée","Offre refusée","Offre validée").get(k);
 save(c,"INSERT INTO notifications(utilisateur_id,titre,message) SELECT e.utilisateur_id,?,CONCAT(o.titre,' · ',?) FROM offres o JOIN entreprises e ON e.id=o.entreprise_id WHERE o.id=?",action,text,id);
 save(c,"INSERT INTO notifications(utilisateur_id,titre,message,lue) VALUES(?,?,?,1)",u,"Décision · "+action,r.s("nom")+" · "+r.s("entreprise")+" · "+text);
 });})));pop(box,560,Pos.CENTER);
}
FlowPane offerActions(Row r){
 var bar=ui.flow(badge(r.s("statut")),ui.link("Aperçu étudiant ↗",()->preview(r)));
 if(r.s("statut").equals("EN_ATTENTE"))bar.getChildren().addAll(ui.link("Refuser",()->decision(r,1)),ui.action("Demander une correction",false,()->decision(r,0)),ui.action("Valider l’offre",true,()->decision(r,2)));
 return bar;
}
void password(){
 var v=ui.card(ui.title("Modifier le mot de passe"));var a=new PasswordField();var b=new PasswordField();var d=new PasswordField();
 v.getChildren().addAll(detail("Mot de passe actuel"),a,detail("Nouveau mot de passe"),b,detail("Confirmer le nouveau mot de passe"),d,ui.line(ui.action("Annuler",false,this::closePop),ui.action("Enregistrer",true,()->{
 String old=a.getText(),next=b.getText();String error=PasswordValidator.getError(next);
 if(!next.equals(d.getText())||old.equals(next)){ui.alert("Vérifiez la confirmation et choisissez un nouveau mot de passe.");return;}
 if(error!=null&&!error.isEmpty()){ui.alert(error);return;}
 load((c,u,rid)->{var row=rows(c,"SELECT sel,mot_de_passe_hash FROM utilisateurs WHERE id=? FOR UPDATE",u).getFirst();
 if(!PasswordUtil.verifyPassword(old.toCharArray(),row.s("sel"),row.s("mot_de_passe_hash")))throw new SQLException("Mot de passe actuel incorrect.");
 var salt=PasswordUtil.generateSalt();save(c,"UPDATE utilisateurs SET sel=?,mot_de_passe_hash=? WHERE id=?",salt,PasswordUtil.hashPassword(next.toCharArray(),salt),u);});})));
 pop(v,480,Pos.CENTER);
}







void show(){
while(layer.getChildren().size()>1)closePop();nav();body.getChildren().clear();ui.scroll.setVvalue(0);body.setSpacing(17);body.setStyle("-fx-padding:18 25 25 25;");
 if(page<3)body.getChildren().add(ui.ink((page==0?today().format(DateTimeFormatter.ofPattern("EEEE dd MMMM yyyy",Locale.FRANCE)):db.get(8).getFirst().s("etablissement")).toUpperCase(Locale.FRANCE),15,"#a66915",true));
 if(page!=0)body.getChildren().add(big(switch(page){case 1->"Gestion des étudiants";case 2->"Entreprises partenaires";case 3->"Validation des offres";case 4->"Suivi des candidatures";case 6->"Bilans et fichiers";case 7->"Centre de notifications";default->titles[page];}));
 if(page==0){dashboard();return;}if(page==1){directory();return;}if(page==3){catalogue();return;}
 if(page==8){accountPage();return;}
 var mode=new ToggleButton("Liste");mode.setStyle("-fx-padding:9 14;-fx-text-fill:#492614;-fx-background-radius:8;-fx-background-color:#f2e3d2;-fx-font-weight:bold;-fx-cursor:hand;");
 var lines=new SVGPath();lines.setContent("M0 2H15 M0 7H15 M0 12H15");lines.setStroke(col("#714022"));lines.setStrokeWidth(2);mode.setGraphic(lines);
 var q=new TextField();q.setPromptText(switch(page){case 2->"Entreprise, ville ou secteur";case 4->"Candidat, école ou offre";case 5->"Étudiant ou entreprise";case 6->"Étudiant ou fichier PDF";default->"Rechercher un message";});q.setPrefWidth(181);
 q.setStyle("-fx-prompt-text-fill:#856650;-fx-background-color:#fffaf4;-fx-background-radius:9;");
 var second=new ComboBox<String>();String field=page==2?"secteur":"entreprise";
 second.getItems().add(page==2?"Tous secteurs":"Toutes entreprises");
 db.get(page).stream().map(r->r.s(field)).filter(x->!x.isBlank()).distinct().sorted().forEach(second.getItems()::add);
 second.getSelectionModel().selectFirst();second.setPrefWidth(190);
 var filter=new ComboBox<String>();filter.getItems().add("Tous");String key=page==1?"filiere":page==2?"ville":page==7?"lue":"statut";
 db.get(page).stream().map(r->key.equals("lue")?(r.s(key).equals("0")?"Non lu":"Lu"):key.equals("statut")?label(r.s(key)):r.s(key)).distinct().forEach(filter.getItems()::add);if(page==4)filter.getItems().add("À affecter");if(page==3)filter.getItems().add("Actives");if(page==5)filter.getItems().add("Hors annulations");
 if(!requested.isEmpty()&&!filter.getItems().contains(requested))filter.getItems().add(requested);
 filter.setValue(requested.isEmpty()?"Tous":requested);requested="";
 var count=ui.title("");var list=new VBox(preferences().getBoolean("dense0",false)?3:10);var visible=new ArrayList<Row>();
 var school=new ComboBox<String>();Runnable redraw=()->{list.getChildren().clear();visible.clear();for(var r:db.get(page)){
 String v=key.equals("lue")?(r.s(key).equals("0")?"Non lu":"Lu"):key.equals("statut")?label(r.s(key)):r.s(key);
 if(page==4&&school.getSelectionModel().getSelectedIndex()>0&&!school.getValue().equals(r.s("ecole")))continue;if(second.getSelectionModel().getSelectedIndex()>0&&!second.getValue().equals(r.s(field)))continue;
 if((filter.getValue().equals("Tous")||filter.getValue().equals(v)||("À affecter".equals(filter.getValue())&&ready(r))||("Actives".equals(filter.getValue())&&active(r))||("Hors annulations".equals(filter.getValue())&&!r.s("statut").equals("ANNULEE")))&&r.values().toString().toLowerCase(Locale.ROOT).contains(q.getText().strip().toLowerCase(Locale.ROOT))){visible.add(r);}}
 count.setText(visible.size()+" / "+db.get(page).size());if(mode.isSelected())for(var r:visible)list.getChildren().add(item(r,page));
 else if(!visible.isEmpty()||page==7)list.getChildren().add(switch(page){
 case 2->partners(visible);case 4->kanban(visible);case 5->planning(visible);case 6->library(visible);default->history(visible);});
 if(visible.isEmpty()&&page!=7)list.getChildren().add(ui.card(ui.title(page==6?"Aucun bilan à afficher":page==7?"Aucun message à afficher":"Aucun résultat"),ui.ink(page==6?"Déposez un PDF depuis une affectation.":"Vérifiez les filtres ou actualisez la liste.",14,"#613920",false)));};
 filter.setPrefWidth(135);var tools=ui.flow(count,q,filter);tools.setHgap(6);
 if(page!=7)tools.getChildren().add(second);
 second.setOnAction(e->redraw.run());
 tools.getChildren().addAll(ui.action("↺ Effacer",false,()->{q.clear();school.getSelectionModel().selectFirst();filter.getSelectionModel().selectFirst();second.getSelectionModel().selectFirst();redraw.run();}),ui.action("Actualiser",false,()->load(null)),ui.action("Exporter CSV",false,()->export(visible)));
 tools.getChildren().add(mode);
 if(page==5||page==6){
 for(Node n:tools.getChildren())if(n instanceof Button b){
 if(b.getText().equals("Actualiser")||b.getText().contains("Effacer")){
 boolean clear=b.getText().contains("Effacer");
 b.setTooltip(new Tooltip(clear?"Effacer les filtres":"Actualiser"));
 b.setAccessibleText(b.getTooltip().getText());b.setText(clear?"×":"↻");b.setStyle("-fx-font-size:17;-fx-padding:6 10;");}
 if(b.getText().equals("Exporter CSV")){b.setText("↓ CSV");b.setTooltip(new Tooltip("Exporter les résultats en CSV"));}
 }
 }
 mode.setOnAction(e->{mode.setText(!mode.isSelected()?"Liste":switch(page){case 2->"Galerie";case 4->"Kanban";case 5->"Planning";case 6->"Dossiers";default->"Historique";});redraw.run();});
 if(page==4){
 school.getItems().add("Établissements");db.get(4).stream().map(r->r.s("ecole")).distinct().sorted().forEach(school.getItems()::add);school.getSelectionModel().selectFirst();
 school.setOnAction(e->redraw.run());
 tools.getChildren().removeAll(filter,second);
 var options=ui.flow(filter,second,school,ui.action("À affecter",false,()->filter.setValue("À affecter")));
 options.setVisible(false);options.managedProperty().bind(options.visibleProperty());
 tools.getChildren().add(2,ui.action("Filtres",false,()->options.setVisible(!options.isVisible())));
 body.getChildren().add(tools);body.getChildren().add(options);}if(page==7)tools.getChildren().add(ui.action("Tout marquer comme lu",false,()->{if(db.get(7).stream().anyMatch(r->r.s("lue").equals("0")))load((c,u,rid)->save(c,"UPDATE notifications SET lue=1 WHERE utilisateur_id=? AND lue=0",u));}));
 if(page==6)tools.getChildren().add(ui.action("+ Déposer un PDF",true,this::chooseStage));
 if(page==5)tools.getChildren().add(ui.action("+ Nouvelle affectation",true,()->assign(null)));
 q.textProperty().addListener(o->redraw.run());filter.setOnAction(e->redraw.run());redraw.run();if(page!=4)body.getChildren().add(tools);body.getChildren().add(list);
}
Node item(Row r,int k){
 String id=r.s("id"),s=r.s("statut");
 var info=new VBox(4,ui.ink(r.s("nom"),16,"#482819",true));info.setMinWidth(180);HBox.setHgrow(info,Priority.ALWAYS);
 String detail=switch(k){case 1->"ecole filiere niveau email";case 2->"secteur ville telephone";case 3->"entreprise ville date_limite";case 4,5->"offre entreprise";case 6->"fichier depot";default->"message date_creation";};
 info.getChildren().add(ui.ink(Arrays.stream(detail.split(" ")).map(r::s).filter(v->!v.isBlank()).collect(java.util.stream.Collectors.joining("   ·   ")),13,"#724930",false));
 var bar=k==5?ui.flow(badge(s)):actions(r,k);if(k==4)bar.getChildren().add(ui.link("Dossier →",()->dossier(r)));if(k==5)bar.getChildren().add(ui.link("Gérer →",()->manage(r)));
 return ui.card(ui.line(ui.avatar("",r.s("nom"),38),info,bar));
}
FlowPane actions(Row r,int k){
 String id=r.s("id"),s=r.s("statut");
 var bar=ui.flow();bar.setPrefWrapLength(169);bar.setMaxWidth(420);
 if(!s.isBlank())bar.getChildren().add(badge(s));
 if(k<=2)bar.getChildren().add(ui.action("Modifier",false,()->edit(r,k)));
 if(k==4&&ready(r))bar.getChildren().add(ui.action("Affecter",true,()->assign(r)));
 if(k==5&&!s.equals("ANNULEE")){
 if(!s.equals("TERMINEE"))for(String st:List.of(s.equals("CONFIRMEE")?"EN_COURS":"TERMINEE","ANNULEE"))bar.getChildren().add(ui.action(st.equals("ANNULEE")?"Annuler":st.equals("EN_COURS")?"Démarrer":"Terminer",false,()->{if(ui.confirm(r.s("nom")+" · "+label(st)+" ?"))load((c,u,rid)->save(c,"UPDATE affectations SET statut=? WHERE id=? AND statut=?",st,id,s));}));
 bar.getChildren().add(ui.action("Déposer PDF",true,()->deposit(id)));}
 if(k==6){bar.getChildren().add(ui.action("Aperçu",false,()->quickLook(r,0)));bar.getChildren().add(ui.action("Télécharger",false,()->download(r)));if(s.equals("A_RELIRE"))bar.getChildren().add(ui.action("Valider",true,()->{validateDoc(r);}));}
 if(k==7&&r.s("lue").equals("0"))bar.getChildren().add(ui.action("Marquer comme lu",false,()->load((c,u,rid)->save(c,"UPDATE notifications SET lue=1 WHERE id=? AND utilisateur_id=?",id,u))));
 return bar;
}
java.util.prefs.Preferences preferences(){return java.util.prefs.Preferences.userNodeForPackage(getClass()).node("responsable-"+db.get(8).getFirst().s("utilisateur_id"));}
Label heading(String s){
 var l=detail(s);l.setStyle("-fx-font-size:16;-fx-font-family:Serif;-fx-font-weight:bold;-fx-text-fill:#432514;");return l;
}
String day(String s){
 try{return LocalDate.parse(s.substring(0,10)).format(DateTimeFormatter.ofPattern("d MMM yyyy",Locale.FRANCE));}
 catch(Exception ex){return s.isBlank()?"Date à préciser":s;}
}
GridPane mosaic(List<Node> cells,int max){
 var grid=new GridPane();grid.setHgap(12);grid.setVgap(12);grid.setMinWidth(0);
 grid.getChildren().addAll(cells);
 Runnable layout=()->{
  int n=Math.max(1,Math.min(max,(int)(grid.getWidth()/(max==4?246:296))));
  if(grid.getColumnConstraints().size()==n)return;
  grid.getColumnConstraints().clear();
  for(int i=0;i<n;i++){var col=new ColumnConstraints();col.setPercentWidth(100d/n);grid.getColumnConstraints().add(col);}
  int i=0;for(Node cell:cells){GridPane.setConstraints(cell,i%n,i/n);GridPane.setValignment(cell,VPos.TOP);i++;}
 };
 layout.run();grid.widthProperty().addListener(o->layout.run());return grid;
}
Node partners(List<Row> rs){
 if(rs.size()<=6)return partnerPage(rs);
 var box=new VBox(12);int[] start={0};Runnable[] draw=new Runnable[1];
 draw[0]=()->{
 int end=Math.min(start[0]+6,rs.size());
 var prev=ui.action("‹ Précédent",false,()->{start[0]-=6;draw[0].run();});
 var next=ui.action("Suivant ›",false,()->{start[0]+=6;draw[0].run();});
 prev.setDisable(start[0]==0);next.setDisable(end==rs.size());
 box.getChildren().setAll(partnerPage(rs.subList(start[0],end)),ui.line(ui.gap(),prev,detail((start[0]+1)+" – "+end+" sur "+rs.size()),next,ui.gap()));
 };
 draw[0].run();return box;
}
Node partnerPage(List<Row> rs){
 var cells=new ArrayList<Node>();
 for(var r:rs){
  var pic=facade(r,false);

  var offers=db.get(3).stream().filter(a->a.s("eid").equals(r.s("id"))).toList();
  var more=ui.action("Voir la fiche  →",false,()->partner(r,0));


  var card=ui.card(pic,ui.line(!r.s("logo").isBlank()||partnerImage(r).isBlank()?ui.avatar(r.s("logo"),r.s("nom"),36):art("R05-Marque-"+partnerImage(r),36),heading(r.s("nom"))),detail(display(r,"secteur")+"   ·   "+display(r,"ville")),new Separator(),
    detail("Offres actives   "+offers.stream().filter(this::active).count()+" / "+offers.size()),ui.flow(more,ui.action("Modifier",true,()->edit(r,2))));
  card.setMinWidth(0);cells.add(card);
 }
 return mosaic(cells,3);
}
int lane(Row r){return switch(r.s("statut")){case "DEPOSEE"->0;case "PRESELECTIONNEE"->1;case "ENTRETIEN"->2;default->3;};}
Node kanban(List<Row> rs){
 var cells=new ArrayList<Node>();String[] titles={"Déposées","Présélection","Entretiens","Décisions"};
 for(int i=0;i<4;i++){
  int j=i;var group=rs.stream().filter(r->lane(r)==j).toList();
  var v=new VBox(9,heading(titles[i]+"   ·   "+group.size()));v.setMinWidth(0);
  v.setStyle("-fx-background-color:"+List.of("#f5e7d7","#f1e9d5","#e9eadb","#ede3dc").get(i)+";-fx-padding:10;-fx-background-radius:12;");
  for(var r:group){
   var dossier=new VBox(5,detail(display(r,"ecole")),detail(display(r,"filiere")),detail(display(r,"email")));
   dossier.setVisible(false);dossier.managedProperty().bind(dossier.visibleProperty());
   var toggle=ui.action("Dossier →",false,()->dossier(r));
   var card=ui.card(ui.line(ui.avatar("",r.s("nom"),31),heading(r.s("nom"))),detail(r.s("offre")),detail(r.s("entreprise")+" · "+day(r.s("date_candidature"))),actions(r,4),toggle,dossier);
   card.setMinWidth(0);v.getChildren().add(card);
  }
  if(group.size()>2){
   var rest=new VBox(9);while(v.getChildren().size()>3)rest.getChildren().add(v.getChildren().remove(3));
   rest.setVisible(false);rest.managedProperty().bind(rest.visibleProperty());
   var more=ui.action("Voir les "+group.size(),false,()->{});
   more.setOnAction(e->{rest.setVisible(!rest.isVisible());more.setText(rest.isVisible()?"Réduire":"Voir les "+group.size());});
   v.getChildren().addAll(rest,more);
  }
  if(group.isEmpty())v.getChildren().add(detail("Aucun dossier à cette étape."));
  cells.add(v);
 }
 return mosaic(cells,4);
}
YearMonth startMonth;
LocalDate parsed(String date){try{return LocalDate.parse(date.substring(0,10));}catch(Exception ex){return null;}}
Node planning(List<Row> rs){
 var timeline=new VBox(9);var side=new VBox(10);
 if(startMonth==null)startMonth=rs.stream().map(r->parsed(r.s("date_debut"))).filter(Objects::nonNull).sorted().map(YearMonth::from).findFirst().orElse(YearMonth.from(today()));
 Runnable draw=()->{
  timeline.getChildren().clear();side.getChildren().clear();
  var first=startMonth.atDay(1);var end=startMonth.plusMonths(6).atDay(1);
  double total=end.toEpochDay()-first.toEpochDay();
  var months=new HBox();var names=new Label("Étudiant / entreprise");names.setPrefWidth(195);months.getChildren().add(names);
  for(int i=0;i<6;i++){
   var m=startMonth.plusMonths(i);var l=detail(m.format(DateTimeFormatter.ofPattern("MMM yy",Locale.FRANCE)));
   l.prefWidthProperty().bind(months.widthProperty().subtract(195).multiply(m.lengthOfMonth()/total));months.getChildren().add(l);
  }
  timeline.getChildren().add(months);int count=0;
  for(var r:rs){
   var a=parsed(r.s("date_debut"));var b=parsed(r.s("date_fin"));
   if(a!=null&&b!=null&&(a.compareTo(end)>=0||b.isBefore(first)))continue;
   count++;
   var name=new VBox(3,heading(r.s("nom")),detail(r.s("entreprise")));name.setPrefWidth(185);name.setMinWidth(185);name.setMaxWidth(185);
   var track=new Pane();track.setMinWidth(0);track.setPrefHeight(22);track.setStyle("-fx-background-color:#f3eadf;-fx-background-radius:8;");HBox.setHgrow(track,Priority.ALWAYS);
   if(a!=null&&b!=null&&!b.isBefore(a)){
    double left=Math.max(0,(a.toEpochDay()-first.toEpochDay())/total);
    double right=Math.min(1,(b.toEpochDay()+1-first.toEpochDay())/total);
    var bar=new Rectangle();bar.setManaged(false);bar.setHeight(18);bar.setY(2);bar.setArcWidth(12);bar.setArcHeight(12);
    bar.xProperty().bind(track.widthProperty().multiply(left));bar.widthProperty().bind(track.widthProperty().multiply(right-left));
    bar.setFill(col(switch(r.s("statut")){case "EN_COURS"->"#80803f";case "ANNULEE"->"#aa9b90";case "TERMINEE"->"#60412d";default->"#c58032";}));
    track.getChildren().add(bar);
   }
   var options=actions(r,5);options.setVisible(false);options.managedProperty().bind(options.visibleProperty());
   var row=new HBox(10,name,new VBox(4,track,detail(day(r.s("date_debut"))+" – "+day(r.s("date_fin")))),ui.action("Gérer",false,()->manage(r)));
   HBox.setHgrow(row.getChildren().get(1),Priority.ALWAYS);
   timeline.getChildren().addAll(new Separator(),row,options);
  }
  if(count==0)timeline.getChildren().add(detail("Aucun stage sur cette période. Changez de semestre."));
  side.getChildren().addAll(heading("Période affichée"),ui.title(count+" sur "+rs.size()+" dans la période"),detail(day(first.toString())+" — "+day(end.minusDays(1).toString())),new Separator(),heading("Tous les résultats filtrés"));
  for(String s:List.of("CONFIRMEE","EN_COURS","TERMINEE","ANNULEE"))side.getChildren().add(ui.line(new Circle(5,col(switch(s){case "EN_COURS"->"#80803f";case "ANNULEE"->"#aa9b90";case "TERMINEE"->"#60412d";default->"#c58032";})),detail(label(s)),ui.gap(),heading(""+rs.stream().filter(r->r.s("statut").equals(s)).count())));
 };
 draw.run();
 return Atelier.columns(List.of(ui.card(ui.flow(ui.title("Planning"),ui.action("‹ 6 mois",false,()->{startMonth=startMonth.minusMonths(6);draw.run();}),ui.action("Aujourd’hui",false,()->{startMonth=YearMonth.from(today());draw.run();}),ui.action("6 mois ›",false,()->{startMonth=startMonth.plusMonths(6);draw.run();})),timeline),ui.card(side)),74,930);
}
Node library(List<Row> rs){
 var folders=new VBox(8,heading("Dossiers"));var files=new VBox(6);var preview=new VBox(8);
 var years=new TreeMap<String,List<Row>>(Comparator.reverseOrder());
 for(var r:rs)years.computeIfAbsent(r.s("depot").split("-")[0],k->new ArrayList<>()).add(r);
 java.util.function.Consumer<List<Row>> open=items->{
  files.getChildren().setAll(heading("Documents  ·  "+items.size()),new Separator());
  var group=new ToggleGroup();
  for(var r:items){
   var b=new ToggleButton();b.setToggleGroup(group);b.setAlignment(Pos.CENTER_LEFT);b.setMaxWidth(Double.MAX_VALUE);b.setMinWidth(0);
   b.setGraphic(new VBox(4,heading("PDF   "+r.s("fichier")),detail(r.s("nom")+" · "+day(r.s("depot")))));
   b.selectedProperty().addListener(o->b.setStyle("-fx-padding:10;-fx-background-radius:8;-fx-background-color:"+(b.isSelected()?"#f5e2c6":"#fffaf3")+";"));
   b.setOnAction(e->{b.setSelected(true);preview.getChildren().setAll(ui.title("Fiche du document"),new Separator(),heading(r.s("fichier")),detail("Déposé le "+day(r.s("depot"))),heading(r.s("nom")),detail(r.s("entreprise")),detail(r.s("offre")),actions(r,6),miniature(r));});
   files.getChildren().add(b);if(group.getToggles().size()==1)b.fire();else b.setStyle("-fx-padding:10;-fx-background-color:#fffaf3;");
  }
 };
 folders.getChildren().add(ui.action("Tout voir",true,()->open.accept(rs)));
 years.forEach((y,list)->folders.getChildren().add(ui.action(y+"  ·  "+list.size(),false,()->open.accept(list))));
 open.accept(rs);return Atelier.columns(List.of(ui.card(folders),Atelier.columns(List.of(ui.card(files),ui.card(preview)),52,670)),19,910);
}
Node history(List<Row> rs){
 var line=new VBox(preferences().getBoolean("dense0",false)?4:10);String last="";
 for(var r:rs){
  var date=day(r.s("date_creation"));if(!last.equals(date)){line.getChildren().add(heading(date));last=date;}
  var dot=new Circle(5,col(r.s("lue").equals("0")?"#c27a24":"#c6b5a2"));
  var content=new VBox(5,heading(r.s("nom")),detail(r.s("message")));HBox.setHgrow(content,Priority.ALWAYS);
  line.getChildren().add(ui.card(ui.line(dot,content,actions(r,7))));
 }
 if(rs.isEmpty())line.getChildren().add(detail("Aucune notification pour cette sélection."));
 var side=ui.card(ui.title("À suivre"),detail("Dossiers qui demandent votre attention"),new Separator());
 for(int k:new int[]{3,4,6}){
  String status=k==3?"En attente":k==4?"À affecter":"À relire";
  long n=db.get(k).stream().filter(r->k==4?ready(r):r.s("statut").equals(k==3?"EN_ATTENTE":"A_RELIRE")).count();
  side.getChildren().addAll(heading(titles[k]),ui.action(status+"   ·   "+n,false,()->go(k,status)));
 }
 return Atelier.columns(List.of(line,side),70,790);
}
void accountPage(){
 var me=db.get(8).getFirst();
 var left=ui.card(ui.avatar("",userName(),76),ui.title(userName()+" "+me.s("nom")),heading("Responsable des stages"),new Separator(),detail(mail),detail(display(me,"etablissement")),detail("Téléphone · "+display(me,"telephone")),ui.action("Déconnexion",false,this::logout));
 left.setAlignment(Pos.TOP_CENTER);left.setSpacing(16);left.setPadding(new Insets(24));
 var fields=new ArrayList<TextField>();var nodes=new ArrayList<Node>();
 for(String k:List.of("prenom","nom","telephone","etablissement")){
  var t=new TextField(me.s(k));if(k.equals("telephone"))t.setPromptText("Numéro de téléphone");fields.add(t);
  nodes.add(new VBox(5,detail(List.of("Prénom","Nom","Téléphone","Établissement").get(fields.size()-1)),t));
 }
 var saveButton=ui.action("Enregistrer les modifications",true,()->{
  var values=fields.stream().map(f->f.getText().strip()).toList();
  var tel=values.get(2);
  if(values.get(0).isBlank()||values.get(1).isBlank()||values.get(0).length()>100||values.get(1).length()>100||values.get(3).length()>200){ui.alert("Vérifiez le prénom, le nom et l’établissement.");return;}
  if(!tel.isEmpty()&&!tel.matches("[+0-9(). -]{6,30}")){ui.alert("Vérifiez le numéro de téléphone.");return;}
  load((c,u,rid)->save(c,"UPDATE responsables SET prenom=?,nom=?,telephone=?,etablissement=? WHERE id=? AND utilisateur_id=?",values.get(0),values.get(1),tel,values.get(3),rid,u));
 });
 var compact=new CheckBox("Notifications compactes");compact.setSelected(preferences().getBoolean("dense0",false));compact.setOnAction(e->preferences().putBoolean("dense0",compact.isSelected()));
 var main=ui.card(ui.title("Informations personnelles"),Atelier.columns(nodes,50,490),ui.line(ui.gap(),ui.action("Annuler",false,this::show),saveButton),new Separator(),ui.title("Préférences"),detail("Heure locale · Casablanca"),compact,ui.flow(ui.action("Mes notifications",false,()->go(7,"")),ui.action("Actualiser",false,()->load(null))));
 body.getChildren().addAll(Atelier.columns(List.of(left,main),32,750),ui.card(ui.line(ui.title("Sécurité"),ui.gap(),ui.action("Modifier le mot de passe",false,this::password))));
}
void edit(Row r,int k){
 var names=k==1?List.of("prenom","nom","ecole","filiere","niveau","ville","telephone"):List.of("raison_sociale","secteur","ville","telephone","adresse","site_web","description");
 var form=ui.card(ui.title(r.s("nom")));var fields=new ArrayList<TextField>();
 for(String n:names){var f=new TextField(r.s(n.equals("nom")?"patronyme":n.equals("raison_sociale")?"nom":n));fields.add(f);form.getChildren().addAll(new Label(switch(n){case "ecole"->"École";case "filiere"->"Filière";case "telephone"->"Téléphone";case "site_web"->"Site web";default->n.substring(0,1).toUpperCase()+n.substring(1);}),f);}
 form.getChildren().add(ui.flow(ui.action("Annuler",false,this::closePop),ui.action("Enregistrer",true,()->{
 var values=new ArrayList<Object>();for(var f:fields)values.add(f.getText().strip());if(values.subList(0,k==1?4:3).contains("")){ui.alert("Complétez les champs obligatoires.");return;}values.add(r.s("id"));
 load((c,u,rid)->save(c,"UPDATE "+(k==1?"etudiants":"entreprises")+" SET "+String.join("=?,",names)+"=? WHERE id=?",values.toArray()));})));
 pop(form,630,Pos.CENTER);
}
java.io.File file(boolean write,String ext){
 var f=new FileChooser();f.getExtensionFilters().add(new FileChooser.ExtensionFilter(ext,"*."+ext));if(write)f.setInitialFileName("Internova-"+page+"."+ext);
 return write?f.showSaveDialog(root.getScene().getWindow()):f.showOpenDialog(root.getScene().getWindow());
}
void deposit(String id){
 var f=file(false,"pdf");if(f==null)return;sendPdf(id,f);}
void sendPdf(String id,java.io.File f){if(!ui.confirm("Enregistrer ce PDF dans MySQL ?"))return;
 load((c,u,rid)->{if(f.length()>5000000)throw new SQLException("PDF limité à 5 Mo.");
 byte[] bytes=Files.readAllBytes(f.toPath());PiecesEntreprise.preview(bytes);if(bytes.length<5||!new String(bytes,0,5).equals("%PDF-"))throw new SQLException("PDF attendu.");
 if(rows(c,"SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='internova_bilans'").isEmpty())
 throw new SQLException("Module bilans absent. Consultez la migration séparée.");
 save(c,"INSERT INTO internova_bilans(affectation_id,fichier,contenu) SELECT id,?,? FROM affectations WHERE id=? AND statut<>'ANNULEE'",f.getName(),bytes,id);page=6;});
}
byte[] document(Connection c,Row r)throws Exception{
 try(var p=c.prepareStatement("SELECT b.contenu FROM internova_bilans b JOIN affectations a ON a.id=b.affectation_id WHERE b.id=? AND a.id=? AND a.statut<>'ANNULEE' AND OCTET_LENGTH(b.contenu)<=5000000")){
 p.setString(1,r.s("id"));p.setString(2,r.s("aid"));try(var rs=p.executeQuery()){
 if(!rs.next())throw new SQLException("Document inaccessible.");return rs.getBytes(1);}}
}
private long generation;
Node miniature(Row r){
 var slot=new VBox(6);slot.setAlignment(Pos.CENTER);long ticket=++generation;
 var pause=new javafx.animation.PauseTransition(javafx.util.Duration.millis(250));
 pause.setOnFinished(e->{
 if(ticket!=generation||closed||slot.getScene()==null)return;
 var task=new javafx.concurrent.Task<byte[]>(){
 protected byte[] call()throws Exception{
 try(var c=DatabaseConnection.getConnection()){
 if(rows(c,"SELECT r.id FROM responsables r JOIN utilisateurs u ON u.id=r.utilisateur_id WHERE u.email=? AND u.actif=1 AND u.role='RESPONSABLE'",mail).isEmpty())return null;
 try(var doc=org.apache.pdfbox.Loader.loadPDF(document(c,r));var out=new java.io.ByteArrayOutputStream()){
 if(doc.isEncrypted()||doc.getNumberOfPages()==0)return null;
 var rect=doc.getPage(0).getCropBox();float max=Math.max(rect.getWidth(),rect.getHeight());
 if(!(max>0&&max<20000))return null;
 var renderer=new org.apache.pdfbox.rendering.PDFRenderer(doc);renderer.setSubsamplingAllowed(true);
 javax.imageio.ImageIO.write(renderer.renderImage(0,Math.min(1f,450f/max)),"png",out);return out.toByteArray();
 }}}
 };
 task.setOnSucceeded(done->{if(ticket==generation&&!closed&&slot.getScene()!=null&&task.getValue()!=null){
 var v=new javafx.scene.image.ImageView(new javafx.scene.image.Image(new java.io.ByteArrayInputStream(task.getValue())));
 v.setPreserveRatio(true);v.setFitHeight(207);v.setFitWidth(235);slot.getChildren().setAll(v);
 }});
 var thread=new Thread(task);thread.setDaemon(true);thread.start();
 });pause.play();return slot;
}
void quickLook(Row r,int index){
 load((c,u,rid)->{
 try(var doc=org.apache.pdfbox.Loader.loadPDF(document(c,r));var out=new java.io.ByteArrayOutputStream()){
 int count=doc.getNumberOfPages();if(doc.isEncrypted()||index<0||index>=count)throw new SQLException("Page indisponible.");
 var rect=doc.getPage(index).getCropBox();float max=Math.max(rect.getWidth(),rect.getHeight());
 if(!(max>0&&max<20000))throw new SQLException("Format de page invalide.");
 var renderer=new org.apache.pdfbox.rendering.PDFRenderer(doc);renderer.setSubsamplingAllowed(true);
 javax.imageio.ImageIO.write(renderer.renderImage(index,Math.min(2f,1400f/max)),"png",out);
 var bytes=out.toByteArray();Platform.runLater(()->{if(!closed)reader(r,index,count,bytes);});
 }},false);
}
void reader(Row r,int index,int count,byte[] bytes){
 var im=new javafx.scene.image.ImageView(new javafx.scene.image.Image(new java.io.ByteArrayInputStream(bytes)));im.setPreserveRatio(true);im.setFitWidth(500);
 var prev=ui.action("‹",false,()->quickLook(r,index-1));prev.setDisable(index==0);
 var next=ui.action("›",false,()->quickLook(r,index+1));next.setDisable(index+1>=count);
 var tools=ui.flow(prev,detail("Page "+(index+1)+" sur "+count),next,ui.action("−",false,()->im.setFitWidth(Math.max(240,im.getFitWidth()-100))),ui.action("+",false,()->im.setFitWidth(Math.min(1400,im.getFitWidth()+100))),ui.action("Télécharger",false,()->download(r)),ui.link("Retour aux bilans",this::closePop));
 var area=new ScrollPane(new StackPane(im));area.setPannable(true);area.setPrefHeight(545);
 var view=ui.card(ui.title("Aperçu du document"),tools,area);if(r.s("statut").equals("A_RELIRE"))view.getChildren().add(ui.action("Valider",true,()->validateDoc(r)));
 pop(view,940,Pos.CENTER);
}
void download(Row r){
 var f=file(true,"pdf");if(f!=null)load((c,u,rid)->Files.write(f.toPath(),document(c,r)),false);
}
String csv(String v){return (v.matches("(?s)^[=+@-].*")?"'":"")+v.replaceAll("[;\\r\\n\"]"," ");}
void export(List<Row> data){
 if(data.isEmpty()){ui.alert("Aucun résultat à exporter. Effacez les filtres.");return;}var f=file(true,"csv");if(f==null)return;
 var keys=page==1?List.of("email","ecole","filiere","niveau","ville"):new ArrayList<>(new TreeSet<>(data.getFirst().keySet()));
 if(page!=1)keys.removeAll(List.of("cv","photo","logo","lettre_motivation","historique"));try(var w=Files.newBufferedWriter(f.toPath())){w.write(String.join(";",keys)+"\n");for(var r:data)w.write(keys.stream().map(r::s).map(this::csv).collect(java.util.stream.Collectors.joining(";"))+"\n");}catch(Exception e){ui.alert(e.getMessage());}
}
void imports(){
 var f=file(false,"csv");if(f==null)return;
 try{var lines=new ArrayList<>(Files.readAllLines(f.toPath()));if(lines.isEmpty()||!lines.removeFirst().replace("\uFEFF","").equals("email;ecole;filiere;niveau;ville")||lines.isEmpty())throw new Exception("Utilisez le modèle Exporter CSV avec les cinq colonnes.");
 var seen=new HashSet<String>();var updates=new ArrayList<String[]>();
 for(String l:lines){var v=l.split(";",-1);if(v.length!=5||v[1].isBlank()||v[2].isBlank()||!seen.add(v[0].toLowerCase(Locale.ROOT))||db.get(1).stream().noneMatch(r->r.s("email").equalsIgnoreCase(v[0])))throw new Exception("Ligne invalide, doublon ou compte absent · "+(updates.size()+2));updates.add(v);}
 if(ui.confirm("Mettre à jour "+updates.size()+" fiches existantes ?"))load((c,u,rid)->{for(var v:updates)save(c,"UPDATE etudiants e JOIN utilisateurs u ON u.id=e.utilisateur_id SET e.ecole=?,e.filiere=?,e.niveau=?,e.ville=? WHERE u.email=?",v[1],v[2],v[3],v[4],v[0]);});
 }catch(Exception ex){ui.alert(ex.getMessage());}
}
void validateDoc(Row r){
 overlay(ui.card(ui.title("Valider ce bilan ?"),detail(r.s("fichier")),ui.line(ui.action("Annuler",false,this::closePop),ui.action("Valider le bilan",true,()->load((c,u,rid)->save(c,"UPDATE internova_bilans b JOIN affectations a ON b.affectation_id=a.id SET b.statut='VALIDEE' WHERE b.id=? AND a.id=? AND a.statut<>'ANNULEE' AND b.statut='A_RELIRE'",r.s("id"),r.s("aid")))))),490,Pos.CENTER);
}
void chooseStage(){
 var cb=new ComboBox<String>();var stages=db.get(5).stream().filter(r->!r.s("statut").equals("ANNULEE")).toList();
 for(var a:stages)cb.getItems().add("#"+a.s("id")+"   "+a.s("nom")+" · "+a.s("entreprise"));
 cb.setPromptText("Sélectionner une affectation");cb.setMaxWidth(Double.MAX_VALUE);
 var selected=new java.io.File[1];var name=detail("PDF uniquement · 5 Mo maximum");
 pop(ui.card(ui.title("Déposer un PDF"),cb,ui.action("Choisir un PDF",false,()->{var f=file(false,"pdf");if(f!=null){selected[0]=f;name.setText(f.getName());}}),name,ui.line(ui.action("Annuler",false,this::closePop),ui.action("Déposer",true,()->{
 int i=cb.getSelectionModel().getSelectedIndex();if(i<0||selected[0]==null){ui.alert("Choisissez une affectation et un PDF.");return;}sendPdf(stages.get(i).s("id"),selected[0]);}))),540,Pos.CENTER);
}
void offerMenu(List<Row> visible){
 pop(ui.card(ui.action("Exporter en CSV",false,()->export(visible)),ui.action("Historique des décisions",false,this::decisions),ui.link("Fermer",this::closePop)),330,Pos.TOP_RIGHT);
}
void decisions(){
 var v=ui.card(ui.line(ui.title("Historique des décisions"),ui.gap(),ui.action("Fermer",false,this::closePop)));
 for(var r:db.get(7))if(r.s("nom").startsWith("Décision · "))v.getChildren().addAll(detail(r.s("date_creation")),heading(r.s("nom")),detail(r.s("message")),new Separator());
 if(v.getChildren().size()==1)v.getChildren().add(detail("Aucune décision enregistrée pour ce compte."));pop(v,790,Pos.CENTER);
}
void filterPanel(List<ComboBox<String>> filters){
 var v=ui.card(ui.title("Filtres avancés"));var draft=new ArrayList<ComboBox<String>>();
 for(var f:filters){var x=new ComboBox<String>();x.getItems().setAll(f.getItems());x.setValue(f.getValue());x.setMaxWidth(Double.MAX_VALUE);v.getChildren().addAll(detail(f.getItems().getFirst()),x);draft.add(x);}
 v.getChildren().add(ui.flow(ui.link("Réinitialiser",()->draft.forEach(x->x.getSelectionModel().selectFirst())),ui.action("Appliquer",true,()->{for(int i=0;i<filters.size();i++)filters.get(i).setValue(draft.get(i).getValue());closePop();}),ui.link("Annuler",this::closePop)));pop(v,400,Pos.CENTER_RIGHT);
}
void assign(Row initial){
 var list=db.get(4).stream().filter(this::ready).toList();var box=new ComboBox<String>();
 for(var r:list)box.getItems().add("#"+r.s("id")+"   "+r.s("nom")+" · "+r.s("entreprise")+" · "+r.s("offre"));
 box.setPromptText("Choisir un dossier accepté");box.setMaxWidth(Double.MAX_VALUE);
 var form=new PeriodForm(initial);var dates=detail("");box.setOnAction(e->{int i=box.getSelectionModel().getSelectedIndex();if(i>=0){var row=list.get(i);form.select(row);dates.setText(row.s("date_debut")+"  —  "+row.s("date_fin"));}});
 if(initial!=null)box.getSelectionModel().select(list.indexOf(initial));
 pop(ui.card(ui.title("Nouvelle affectation"),detail(list.isEmpty()?"Aucun dossier accepté disponible":"Étudiant · Entreprise et mission"),box,form.pane,ui.line(ui.action("Annuler",false,this::closePop),ui.action("Confirmer l’affectation",true,()->{int i=box.getSelectionModel().getSelectedIndex();if(i>=0){var op=form.write(list.get(i),true);if(op!=null)confirmAssignment(list.get(i),op);}else ui.alert("Choisissez un dossier.");}))),640,Pos.CENTER);
}

void confirmAssignment(Row r,Work op){String id=r.s("id");load((c,u,rid)->{
 var row=rows(c,"SELECT s.id,s.utilisateur_id,o.id oid,o.nombre_places FROM candidatures a JOIN etudiants s ON s.id=a.etudiant_id JOIN offres o ON o.id=a.offre_id WHERE a.id=? AND a.statut='ACCEPTEE' FOR UPDATE",id).getFirst();
 if(!rows(c,"SELECT a.id FROM affectations a JOIN candidatures b ON b.id=a.candidature_id WHERE b.etudiant_id=? AND a.statut IN ('CONFIRMEE','EN_COURS') FOR UPDATE",row.s("id")).isEmpty()||rows(c,"SELECT a.id FROM affectations a JOIN candidatures b ON b.id=a.candidature_id WHERE b.offre_id=? AND a.statut<>'ANNULEE' FOR UPDATE",row.s("oid")).size()>=Integer.parseInt(row.s("nombre_places")))throw new SQLException("Étudiant déjà affecté ou offre complète.");
 if(rows(c,"SELECT id FROM affectations WHERE candidature_id=?",id).isEmpty())save(c,"INSERT INTO affectations(candidature_id,responsable_id,statut) VALUES(?,?,'CONFIRMEE')",id,rid);
 else save(c,"UPDATE affectations SET statut='CONFIRMEE',responsable_id=?,date_affectation=NOW() WHERE candidature_id=? AND statut='ANNULEE'",rid,id);
 op.run(c,u,rid);save(c,"INSERT INTO notifications(utilisateur_id,titre,message) VALUES(?,?,?)",row.s("utilisateur_id"),"Stage confirmé",r.s("entreprise")+" · "+r.s("offre"));});}
}
