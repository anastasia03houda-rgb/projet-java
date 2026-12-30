package ma.emsi.internova.controller;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
class DureeTest {
    private String duration(String end) {
        var row=new EntrepriseController.Row();
        row.put("date_debut","2027-01-01");
        row.put("date_fin",end);
        return EntrepriseController.duration(row);
    }
    @Test void missing(){ assertEquals("Durée à préciser",duration("")); }
    @Test void semester(){ assertEquals("6 mois",duration("2027-06-30")); }
    @Test void shortTerm(){ assertEquals("12 j",duration("2027-01-12")); }
    @Test void ninetyDays(){ assertEquals("3 mois",duration("2027-03-31")); }
}
