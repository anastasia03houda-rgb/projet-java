package ma.emsi.internova.controller;

import static ma.emsi.internova.controller.EntrepriseController.*;
import java.io.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.pdfbox.rendering.PDFRenderer;

final class PiecesEntreprise {
    static final int MAX=5_000_000;
    static final List<String> TYPES=List.of("Convention de stage","Rapport de stage","Attestation de stage");
    private static final String JOIN=" FROM internova_pieces_entreprise p JOIN affectations a ON p.affectation_id=a.id JOIN candidatures ca ON ca.id=a.candidature_id JOIN offres o ON o.id=ca.offre_id WHERE p.entreprise_id=o.entreprise_id AND o.entreprise_id=? AND a.id=? AND a.statut<>'ANNULEE' AND p.nature=?";
    static List<Row> versions(Connection c,String firm,String stage,String kind)throws SQLException{
        return rows(c,"SELECT p.id,p.depot"+JOIN+" ORDER BY p.id DESC",firm,stage,kind);
    }
    static void store(Connection c,String firm,String stage,String kind,byte[] file)throws Exception{
        if(!TYPES.contains(kind))throw new IllegalArgumentException("Type de document inconnu.");
        preview(file);
        byte[] sum=MessageDigest.getInstance("SHA-256").digest(file);
        try(var ps=c.prepareStatement("INSERT INTO internova_pieces_entreprise(affectation_id,entreprise_id,nature,empreinte,contenu) SELECT a.id,o.entreprise_id,?,?,? FROM affectations a JOIN candidatures ca ON ca.id=a.candidature_id JOIN offres o ON o.id=ca.offre_id WHERE o.entreprise_id=? AND a.id=? AND a.statut<>'ANNULEE'")){
            ps.setString(1,kind);ps.setBytes(2,sum);ps.setBytes(3,file);ps.setString(4,firm);ps.setString(5,stage);
            if(ps.executeUpdate()!=1)throw new SQLException("Dossier inaccessible");
        }
    }
    static byte[] fetch(Connection c,String firm,String stage,String kind,String version)throws SQLException{
        try(var ps=c.prepareStatement("SELECT p.contenu"+JOIN+" AND p.id=?")){
            ps.setString(1,firm);ps.setString(2,stage);ps.setString(3,kind);ps.setString(4,version);
            try(var rs=ps.executeQuery()){if(!rs.next())throw new SQLException("Version absente");return rs.getBytes(1);}
        }
    }
    static byte[] preview(byte[] pdf)throws IOException{
        if(pdf.length>MAX||pdf.length<5||!new String(pdf,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-"))throw new IOException("Format ou taille incorrects");
        try(var doc=Loader.loadPDF(pdf);var out=new ByteArrayOutputStream()){
            if(doc.isEncrypted()||doc.getNumberOfPages()<1)throw new IOException("Document protégé ou vide");
            var rect=doc.getPage(0).getCropBox();float max=Math.max(rect.getWidth(),rect.getHeight());
            if(!(max>0&&max<20000))throw new IOException("Dimensions non prises en charge");
            var renderer=new PDFRenderer(doc);renderer.setSubsamplingAllowed(true);
            javax.imageio.ImageIO.write(renderer.renderImage(0,Math.min(2f,950f/max)),"png",out);return out.toByteArray();
        }
    }
    static byte[] attestation(String entreprise,String nom,String poste,String dates)throws IOException{
        try(var doc=new PDDocument();var out=new ByteArrayOutputStream()){
            var page=new PDPage();doc.addPage(page);
            try(var stream=new PDPageContentStream(doc,page)){
                var font=new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN);
                stream.beginText();stream.newLineAtOffset(54,710);stream.setFont(font,23);
                stream.showText("Attestation de stage");stream.setFont(font,14);stream.setLeading(24);
                for(String text:List.of("Projet pour signature",entreprise,"Atteste que "+nom+" a effectué un stage.",poste,dates,"Signature de l’entreprise")){
                    stream.newLine();
                    StringBuilder line=new StringBuilder();
                    for(char ch:text.replaceAll("\\s+"," ").toCharArray()){
                        if(font.getStringWidth(line.toString()+ch)*.014>500){stream.showText(line.toString());stream.newLine();line.setLength(0);}
                        line.append(ch);
                    }
                    stream.showText(line.toString());stream.newLine();
                }
                stream.endText();
            }
            doc.save(out);return out.toByteArray();
        }
    }
}
