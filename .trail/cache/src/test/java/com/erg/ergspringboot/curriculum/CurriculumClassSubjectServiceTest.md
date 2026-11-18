# src/test/java/com/erg/ergspringboot/curriculum/CurriculumClassSubjectServiceTest.java

- CurriculumClassSubjectServiceTest · class · L21-L107 — @ExtendWith(MockitoExtension.class) class CurriculumClassSubjectServiceTest
- service · method · L30-L32 — private CurriculumClassSubjectService service()
- row · method · L34-L40 — private CurriculumClassSubjectAllocation row(String classId, String subjectId, long version)
- getGroupsSubjectsByClassAndReportsTheSetVersion · method · L42-L54 — @Test void getGroupsSubjectsByClassAndReportsTheSetVersion()
- rejectsStaleClientVersionBeforeReplacingTheSet · method · L56-L67 — @Test void rejectsStaleClientVersionBeforeReplacingTheSet()
- replaceDeletesTheScopeThenInsertsOneRowPerClassSubjectWithTheNextVersion · method · L69-L86 — @Test void replaceDeletesTheScopeThenInsertsOneRowPerClassSubjectWithTheNextVersion()
- rejectsSubjectUnknownInTheTenant · method · L88-L100 — @Test void rejectsSubjectUnknownInTheTenant()
- rejectsSchoolOutsideTheCallersScope · method · L102-L106 — @Test void rejectsSchoolOutsideTheCallersScope()
