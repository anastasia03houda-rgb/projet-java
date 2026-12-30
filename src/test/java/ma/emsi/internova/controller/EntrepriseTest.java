package ma.emsi.internova.controller;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import java.io.IOException;
class EntrepriseTest {
    @Test void refusal() {
        assertThrows(IOException.class,()->PiecesEntreprise.preview("texte".getBytes()));
        assertThrows(IOException.class,()->PiecesEntreprise.preview(new byte[5000001]));
        assertThrows(IOException.class,()->PiecesEntreprise.preview("%PDF-1.7".getBytes()));
    }
    @Test void draft() throws Exception {
        var bytes=PiecesEntreprise.attestation("Entreprise École","Étudiante Test","Développement","juin – août");
        try(var pdf=org.apache.pdfbox.Loader.loadPDF(bytes)){
            String text=new org.apache.pdfbox.text.PDFTextStripper().getText(pdf);
            assertTrue(text.contains("Projet pour signature"));
            assertTrue(text.contains("Étudiante Test"));
        }
        assertTrue(PiecesEntreprise.preview(bytes).length>100);
    }
    @Test void resources(){
        for(String image:"BI Data_engineering Data_scientist DevOps Java Web Bureau Facade_sans_bouton Agenda_dore Diplome Logo_AD Formation Equipe Open_space".split(" "))
            assertNotNull(getClass().getResource("/images/entreprise/"+image+".png"),image);
        for(String css:"entreprise recrutement etudiant login register dashboard".split(" "))
            assertNotNull(getClass().getResource("/css/"+css+".css"));
    }
    @Test void invalidDraftId(){
        assertThrows(java.sql.SQLException.class,()->EntrepriseController.deleteDraft(null,"1","draft.%"));
    }
}
