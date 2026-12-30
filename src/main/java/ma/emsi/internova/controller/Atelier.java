package ma.emsi.internova.controller;
import javafx.scene.Node;
import javafx.scene.layout.*;
import javafx.scene.control.*;
import javafx.geometry.Pos;
import java.time.*;
import java.util.*;
import java.time.format.DateTimeFormatter;

final class Atelier {
    static GridPane columns(List<? extends Node> nodes,int pct,int threshold){
        var g=new GridPane();g.setHgap(16);g.setVgap(14);g.setMinWidth(0);
        g.getChildren().addAll(nodes);
        Runnable layout=()->{
            int cols=g.getWidth()<threshold?1:2;
            if(g.getColumnConstraints().size()==cols)return;
            g.getColumnConstraints().clear();
            for(int i=0;i<cols;i++){
                var c=new ColumnConstraints();c.setPercentWidth(cols==1?100:i==0?pct:100-pct);g.getColumnConstraints().add(c);
            }
            int i=0;
            for(Node n:nodes){
                GridPane.setConstraints(n,i%cols,i/cols);GridPane.setValignment(n,javafx.geometry.VPos.TOP);i++;
            }
        };
        layout.run();g.widthProperty().addListener((o,a,b)->layout.run());return g;
    }
    static VBox tail(VBox v,int index){
        var nodes=List.copyOf(v.getChildren().subList(index,v.getChildren().size()));
        v.getChildren().remove(index,v.getChildren().size());
        var left=new VBox(14);left.setMinWidth(0);left.getChildren().addAll(nodes);return left;
    }
    static void split(VBox v,int index,VBox right){
        var left=tail(v,index);right.setMinWidth(0);
        v.getChildren().add(columns(List.of(left,right),62,920));
    }
    static Label label(String s,String style){
        var l=new Label(s);l.setWrapText(true);l.setMinWidth(0);l.setStyle(style);return l;
    }
    static VBox photo(String eyebrow,String text,int height){
        var v=new VBox(5,label(eyebrow,"-fx-text-fill:#ffe4be;-fx-font-size:11;-fx-font-weight:bold;"),
            label(text,"-fx-font-family:Serif;-fx-font-style:italic;-fx-font-size:24;-fx-text-fill:white;"));
        v.setAlignment(Pos.BOTTOM_LEFT);v.setMinHeight(height);
        v.setStyle("-fx-padding:18;-fx-background-radius:12;-fx-background-color:linear-gradient(to top,rgba(35,20,9,.88),rgba(48,30,14,.5) 43%,transparent 95%);");
        var wrap=new VBox(v);VBox.setVgrow(v,Priority.ALWAYS);
        wrap.setStyle("-fx-background-image:url('"+Atelier.class.getResource("/images/patio.png").toExternalForm()+"');-fx-background-size:cover;-fx-background-position:center;");
        var clip=new javafx.scene.shape.Rectangle();clip.widthProperty().bind(wrap.widthProperty());clip.heightProperty().bind(wrap.heightProperty());clip.setArcWidth(22);clip.setArcHeight(22);wrap.setClip(clip);return wrap;
    }
    static VBox calendar(Map<LocalDate,List<String>> dates){
        var now=LocalDate.now(ZoneId.of("Africa/Casablanca"));
        var current=new YearMonth[]{YearMonth.from(now)};
        var title=label("","-fx-font-family:Serif;-fx-font-size:20;-fx-text-fill:#58321a;");
        var prev=new Button("‹");var next=new Button("›");
        prev.setAccessibleText("Mois précédent");next.setAccessibleText("Mois suivant");
        for(var b:List.of(prev,next))b.setStyle("-fx-background-color:#f1e6d7;-fx-text-fill:#68412c;-fx-padding:4 10;-fx-font-size:16;");
        var pad=new Region();HBox.setHgrow(pad,Priority.ALWAYS);var bar=new HBox(6,title,pad,prev,next);bar.setAlignment(Pos.CENTER_LEFT);
        var grid=new GridPane();grid.setVgap(4);grid.setHgap(3);
        for(int i=0;i<7;i++){var c=new ColumnConstraints();c.setPercentWidth(100.0/7);grid.getColumnConstraints().add(c);}
        var detail=label("","-fx-text-fill:#594832;-fx-font-size:13;-fx-padding:6 0 0 0;");
        Runnable draw=()->{
            String m=current[0].format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.FRENCH));title.setText(Character.toUpperCase(m.charAt(0))+m.substring(1));
            grid.getChildren().clear();
            int offset=current[0].atDay(1).getDayOfWeek().getValue()-1;
            int i=0;
            for(String day:List.of("L","M","M","J","V","S","D")){
                var h=label(day,"-fx-font-size:11;-fx-font-weight:bold;-fx-text-fill:#856349;");GridPane.setHalignment(h,javafx.geometry.HPos.CENTER);grid.add(h,i++,0);}
            for(int d=1;d<=current[0].lengthOfMonth();d++){
                var date=current[0].atDay(d);int ix=offset+d-1;
                var b=new Button(""+d);b.setMaxWidth(Double.MAX_VALUE);b.setMinWidth(0);b.setAccessibleText(date.toString());
                boolean event=dates.containsKey(date);
                b.setStyle("-fx-font-weight:normal;-fx-font-size:12;-fx-padding:6 0;-fx-background-radius:7;-fx-background-color:"+(event?"#60633c":date.equals(now)?"#834724":"transparent")+";-fx-text-fill:"+(event||date.equals(now)?"white":"#402e21")+";");
                b.setOnAction(e->detail.setText(date.format(DateTimeFormatter.ofPattern("d MMM",Locale.FRENCH))+"  ·  "+String.join(" / ",dates.getOrDefault(date,List.of("Aucun entretien")))));
                grid.add(b,ix%7,ix/7+1);
            }
            long n=dates.entrySet().stream().filter(e->YearMonth.from(e.getKey()).equals(current[0])).mapToLong(e->e.getValue().size()).sum();
            detail.setText(n==0?"Aucun entretien ce mois-ci":n+" entretien"+(n>1?"s":"")+" ce mois-ci · dates en vert");
        };
        prev.setOnAction(e->{current[0]=current[0].minusMonths(1);draw.run();});next.setOnAction(e->{current[0]=current[0].plusMonths(1);draw.run();});draw.run();
        var v=new VBox(11,bar,grid,new Separator(),detail);
        v.setStyle("-fx-padding:17;-fx-background-color:#fffdf8;-fx-border-color:#e5d6c2;-fx-border-radius:12;-fx-background-radius:12;");return v;
    }
}
