package com.campusfix;
import com.campusfix.model.*;
import com.campusfix.persistence.*;
import com.campusfix.service.*;
import com.campusfix.ui.ComplaintTimelineTest;
import com.campusfix.ui.WindowPreferencesTest;
import com.campusfix.util.CsvExporter;
import java.nio.file.*;
import java.time.*;
import java.util.Set;
public final class SmokeTest {
    private static void require(boolean pass,String message){if(!pass)throw new AssertionError(message);}
    private static void expectFailure(Runnable r){try{r.run();throw new AssertionError("Expected validation error");}catch(ValidationException expected){}}
    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("campusfix-test-");
        try{
            FileTicketRepository repo=new FileTicketRepository(dir.resolve("test.tsv"));
            FileTicketEventRepository eventRepo=new FileTicketEventRepository(dir.resolve("events.tsv"));
            UserDirectory users=new UserDirectory();
            ComplaintService svc=new ComplaintService(repo,eventRepo,users,new WeightedPriorityScorer());
            User student=users.login("student","demo123"), admin=users.login("admin","demo123"), tech=users.login("tech","demo123");
            require(student instanceof Student,"Inheritance: expected Student");
            expectFailure(()->users.login("admin","bad"));
            expectFailure(()->users.login(null,"demo123"));
            expectFailure(()->svc.create(student,"x","too short","B",Category.ELECTRICAL,Severity.HIGH));
            expectFailure(()->svc.create(student," ","Valid description","Library",Category.ELECTRICAL,Severity.HIGH));
            expectFailure(()->svc.create(student,"x".repeat(91),"Valid description","Library",Category.ELECTRICAL,Severity.HIGH));
            expectFailure(()->svc.create(student,"Valid title","x".repeat(1001),"Library",Category.ELECTRICAL,Severity.HIGH));
            expectFailure(()->svc.create(student,"Valid title","Valid description","x".repeat(101),Category.ELECTRICAL,Severity.HIGH));
            Complaint first=svc.create(student,"Broken light fixture","Lights are not working in the study area.","Library 201",Category.ELECTRICAL,Severity.HIGH);
            require(first.getStatus()==Status.OPEN,"New tickets must start OPEN");
            require(svc.visibleTo(student).size()==1,"Student visibility");
            require(svc.visibleTo(tech).isEmpty(),"Unassigned tech visibility");
            for (String search : new String[] {"  " + first.getId() + " ", "light FIXTURE", "library 201", "ELECTRICAL"}) {
                require(ComplaintQueryService.matchingQueueIds(svc.visibleTo(student), Status.OPEN, search)
                    .equals(Set.of(first.getId())), "Search authorized ID, title, location, and category values");
            }
            require(ComplaintQueryService.matchingQueueIds(svc.visibleTo(student), Status.RESOLVED, "library").isEmpty()
                && ComplaintQueryService.matchingQueueIds(svc.visibleTo(tech), null, "library").isEmpty(),
                "Search must combine with status and operate on the authorized queue");
            require(svc.canAssign(admin, first) && !svc.canAssign(student, first)
                && svc.nextStatus(admin, first) == null, "Open complaint actions");
            expectFailure(()->svc.assign(student,first.getId(),users.technicians().get(0)));
            svc.assign(admin,first.getId(),users.technicians().get(0));
            require(svc.visibleTo(tech).size()==1,"Tech ticket visibility");
            Complaint assigned = svc.get(admin, first.getId());
            require(svc.nextStatus(admin, assigned) == Status.IN_PROGRESS
                && svc.nextStatus(tech, assigned) == Status.IN_PROGRESS && svc.nextStatus(student, assigned) == null
                && svc.nextStatus(users.login("tech2", "demo123"), assigned) == null, "Assigned complaint actions");
            expectFailure(()->svc.changeStatus(student,first.getId(),Status.IN_PROGRESS));
            expectFailure(()->svc.changeStatus(tech,first.getId(),Status.RESOLVED));
            svc.changeStatus(tech,first.getId(),Status.IN_PROGRESS);
            require(svc.nextStatus(tech, svc.get(tech, first.getId())) == Status.RESOLVED, "In-progress complaint action");
            svc.changeStatus(tech,first.getId(),Status.RESOLVED,"Replaced the failed light fixture and verified operation.");
            require(svc.visibleTo(student).get(0).getStatus()==Status.RESOLVED,"Resolved transition");
            Complaint resolved = svc.get(admin, first.getId());
            require(!svc.canAssign(admin, resolved) && svc.nextStatus(admin, resolved) == null,
                "Resolved complaints have no assignment or status action");
            require(new FileTicketRepository(dir.resolve("test.tsv")).findAll().size()==1,"Persistence after restart");
            Complaint low=new Complaint(88,"S01","Network issue","Slow WiFi","Hall A",Category.INTERNET,Severity.LOW,LocalDateTime.now(),Status.OPEN,null,LocalDateTime.now());
            Complaint high=new Complaint(89,"S01","Power outage","No power","Hall B",Category.ELECTRICAL,Severity.CRITICAL,LocalDateTime.now(),Status.OPEN,null,LocalDateTime.now());
            PriorityScorer scorer=new WeightedPriorityScorer();
            require(scorer.score(high,LocalDateTime.now())>scorer.score(low,LocalDateTime.now()),"Priority scoring");
            Path csv=dir.resolve("export.csv");CsvExporter.export(csv,svc.all(),svc);
            require(Files.readString(csv).contains("Broken light fixture"),"CSV export");
            System.out.println("PASS: login, inheritance, validation, permissions, assignment, transitions, file persistence, priority scoring, CSV export");
            TicketEventTest.run();
            OperationalIntelligenceTest.run();
            AnalyticsReportingTest.run();
            ComplaintAttachmentTest.run();
            DuplicateComplaintTest.run();
            ResolutionFeedbackTest.run();
            ComplaintTimelineTest.run(dir.resolve("timeline"));
            WindowPreferencesTest.run();
        }finally{
            try(var stream=Files.walk(dir)){stream.sorted(java.util.Comparator.reverseOrder()).forEach(p->{try{Files.deleteIfExists(p);}catch(Exception ignored){}});}
        }
    }
}
