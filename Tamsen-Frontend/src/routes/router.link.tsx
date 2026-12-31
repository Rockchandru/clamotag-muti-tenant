import React, { Suspense } from "react";
import { Navigate } from "react-router";
import { all_routes } from "./all_routes";
import RequireModuleAccess from "../core/rbac/RequireModuleAccess";
import { MODULE } from "../core/rbac/modules";

// import RfidReportsPage from "../pages/rfid-report/RfidReportsPage";
import ActiveUnitsPage from "../pages/rfid-report/report model/ActiveUnitsPage";
import ReportLocationConfigPage from "../pages/rfid-report/report model/ReportLocationConfigPage";
import OfflineRoomReportPage from "../pages/rfid-report/report model/OfflineRoomReportPage";
import DesignationRoomScopedPage from "../pages/rfid-report/report model/DesignationRoomScopedPage";
import NightReportScopedPage from "../pages/rfid-report/report model/NightReportScopedPage";
import DynamicStaffReportPage from "../pages/rfid-report/report model/DynamicStaffReportPage";
import EmployeeReportPage from "../pages/rfid-report/report model/EmployeeReportPage";
import NonPunchingReportPage from "../pages/rfid-report/report model/NonPunchingReportPage";
import RoomReportPage from "../pages/rfid-report/report model/RoomReportpage";
import StaffFoodPage from "../pages/rfid-report/report model/StaffFoodPage";
import SummaryReportPage from "../pages/rfid-report/report model/SummaryReportPage";
import TimingReportPage from "../pages/rfid-report/report model/TimingReportPage";
import TowerReportPage from "../pages/rfid-report/report model/TowerReportPage";

import BranchManagement from "../pages/Administration/Branches/BranchManagement";
import CompanyManagement from "../pages/Administration/Companies/CompanyManagement";
import HierarchyOverview from "../pages/Administration/HierarchyOverview/HierarchyOverview";
import ModuleManagement from "../pages/Administration/Modules/ModuleManagement";
import RegionManagement from "../pages/Administration/Regions/RegionManagement";
import RolesAndPermissions from "../pages/Administration/RolesAndPermissions/RolesAndPermissions";
import UserManagement from "../pages/Administration/Users/UserManagement";
import Error401 from "../pages/authentication/error-401/error401";
import StaffLayout from "../pages/manage-module/staffs/StaffLayout";
import EmailRecipientsPage from "../pages/usercontrol/EmailRecipientsPage";


const Requests = React.lazy(() => import("../pages/requests/requests"));
const AppointmentCalendar = React.lazy(() => import("../pages/appointments/appointmentCalendar"));
const Transactions = React.lazy(() => import("../pages/appointments/transactions"));
const TransactionDetails = React.lazy(() => import("../pages/appointments/transactionDetails"));

const ManageInvoicesDetails = React.lazy(() => import("../pages/manage-module/manage-invoices/manageInvoicesDetails"));

const PlansBillingsSettings = React.lazy(() => import("../pages/manage-module/settings/plansBillingsSettings"));
const AppearanceSettings = React.lazy(() => import("../pages/manage-module/settings/appearanceSettings"));
const NotificationsSettings = React.lazy(() => import("../pages/manage-module/settings/notificationsSettings"));
const PreferencesSettings = React.lazy(() => import("../pages/manage-module/settings/preferencesSettings"));
const SecuritySettings = React.lazy(() => import("../pages/manage-module/settings/securitySettings"));
const ManageAddInvoices = React.lazy(() => import("../pages/manage-module/manage-invoices/manageAddInvoices"));
const Messages = React.lazy(() => import("../pages/manage-module/messages/messages"));
const ManageInvoices = React.lazy(() => import("../pages/manage-module/manage-invoices/manageInvoices"));
const ManageEditInvoices = React.lazy(() => import("../pages/manage-module/manage-invoices/manageEditInvoices"));
const GeneralSettings = React.lazy(() => import("../pages/manage-module/settings/generalSettings"));
const Notifications = React.lazy(() => import("../pages/manage-module/notifications/notifications"));
const StarterPage = React.lazy(() => import("../pages/authentication/starter-page/starterPage"));
const ComingSoon = React.lazy(() => import("../pages/authentication/coming-soon/comingSoon"));
const UnderMaintenance = React.lazy(() => import("../pages/authentication/under-maintenance/underMaintenance"));
const PrivacyPolicy = React.lazy(() => import("../pages/authentication/privacy-policy/privacyPolicy"));
const TermsAndConditions = React.lazy(() => import("../pages/authentication/terms-and-conditions/termsAndConditions"));
const Error404 = React.lazy(() => import("../pages/authentication/error-404/error404"));
const Error500 = React.lazy(() => import("../pages/authentication/error-500/error500"));
const SignUp = React.lazy(() => import("../pages/authentication/register/signUp"));
const ForgotPassword = React.lazy(() => import("../pages/authentication/forgot-password/forgotPassword"));
const ChangePassword = React.lazy(() => import("../pages/authentication/change-password/change-password"));
const LockScreen = React.lazy(() => import("../pages/authentication/lock-screen/lockScreen"));
const Appointment = React.lazy(() => import("../pages/appointments/appointments"));
const AppointmentConsultation = React.lazy(() => import("../pages/appointments/appointmentsConsultation"));
const Pharmacy = React.lazy(() => import("../pages/pharmacy/pharmacy"));
const MedicalResults = React.lazy(() => import("../pages/medical-results/medicalResults"));
const LabResults = React.lazy(() => import("../pages/lab-results/labResults"));
const StartVisits = React.lazy(() => import("../pages/visits/startVisits"));
const Visits = React.lazy(() => import("../pages/visits/visits"));
const DoctorDetails = React.lazy(() => import("../pages/doctors/doctorDetails"));
const EditDoctors = React.lazy(() => import("../pages/doctors/editDoctors"));
const AddDoctors = React.lazy(() => import("../pages/doctors/addDoctors"));
const AllDoctorsList = React.lazy(() => import("../pages/doctors/allDoctorsList"));
const Doctors = React.lazy(() => import("../pages/doctors/doctors"));
const PatientDetailsDocuments = React.lazy(() => import("../pages/patients/patientDetailsDocuments"));
const PatientDetailsMedicalHistory = React.lazy(() => import("../pages/patients/patientDetailsMedicalHistory"));
const PatientDetailsPrescription = React.lazy(() => import("../pages/patients/patientDetailsPrescription"));
const PatientDetailsLabResults = React.lazy(() => import("../pages/patients/patientDetailsLabResults"));
const PatientDetailsVisitHistory = React.lazy(() => import("../pages/patients/patientDetailsVisitHistory"));
const PatientDetailsVitalSigns = React.lazy(() => import("../pages/patients/patientDetailsVitalSigns"));
const PatientDetailsAppointments = React.lazy(() => import("../pages/patients/patientDetailsAppointments"));
const PatientDetails = React.lazy(() => import("../pages/patients/patientDetails"));
const AddPatient = React.lazy(() => import("../pages/patients/addPatient"));

const EditPatient = React.lazy(() => import("../pages/patients/editPatient"));
const AllPatientsList = React.lazy(() => import("../pages/patients/allPatientsList"));
const SocialFeed = React.lazy(() => import("../pages/application/socialFeed"));
const SearchResult = React.lazy(() => import("../pages/application/searchResult"));
const FileManager = React.lazy(() => import("../pages/application/fileManager"));
const KanbanView = React.lazy(() => import("../pages/application/kanbanView"));
const Notes = React.lazy(() => import("../pages/application/notes"));
const Todo = React.lazy(() => import("../pages/application/todo"));
const InvoiceDetails = React.lazy(() => import("../pages/application/invoiceDetails"));
const AddInvoice = React.lazy(() => import("../pages/application/addInvoice"));
const EditInvoice = React.lazy(() => import("../pages/application/editInvoice"));
const Invoice = React.lazy(() => import("../pages/application/invoice"));
const ContactList = React.lazy(() => import("../pages/application/contactList"));
const Contacts = React.lazy(() => import("../pages/application/contacts"));
const EmailDetails = React.lazy(() => import("../pages/application/emailDetails"));
const EmailCompose = React.lazy(() => import("../pages/application/emailCompose"));
const Email = React.lazy(() => import("../pages/application/email"));
const Calendar = React.lazy(() => import("../pages/application/calendar"));
const FormBasicInputs = React.lazy(() => import("../pages/ui-intrerface/forms/form-elements/formBasicInputs"));
const FormCheckboxRadios = React.lazy(() => import("../pages/ui-intrerface/forms/form-elements/formCheckboxRadios"));
const FileUploadPage = React.lazy(() => import("../pages/ui-intrerface/forms/form-elements/formFileupload"));
const FormGridGutters = React.lazy(() => import("../pages/ui-intrerface/forms/form-elements/formGridGutters"));
const FormInputGroups = React.lazy(() => import("../pages/ui-intrerface/forms/form-elements/formInputGroups"));
const FormFloatingLabels = React.lazy(() => import("../pages/ui-intrerface/forms/form-layouts/formFloatingLabels"));
const FormHorizontal = React.lazy(() => import("../pages/ui-intrerface/forms/form-layouts/formHorizontal"));
const FormVertical = React.lazy(() => import("../pages/ui-intrerface/forms/form-layouts/formVertical"));
const FormPickers = React.lazy(() => import("../pages/ui-intrerface/forms/form-pickers/formPickers"));
const FormSelect2 = React.lazy(() => import("../pages/ui-intrerface/forms/form-select2/formSelect2"));
const FormValidation = React.lazy(() => import("../pages/ui-intrerface/forms/form-validation/formValidation"));
const FormWizard = React.lazy(() => import("../pages/ui-intrerface/forms/form-wizard/formWizard"));
const FormMask = React.lazy(() => import("../pages/ui-intrerface/forms/input-masks/inputMasks"));
const ChartApex = React.lazy(() => import("../pages/ui-intrerface/charts/apexcharts"));
const IconBootstrap = React.lazy(() => import("../pages/ui-intrerface/icons/iconBootstrap"));
const IconFlag = React.lazy(() => import("../pages/ui-intrerface/icons/iconFlag"));
const IconFontawesome = React.lazy(() => import("../pages/ui-intrerface/icons/iconFontawesome"));
const IconIonic = React.lazy(() => import("../pages/ui-intrerface/icons/iconIonic"));
const IconMaterial = React.lazy(() => import("../pages/ui-intrerface/icons/iconMaterial"));
const IconPe7 = React.lazy(() => import("../pages/ui-intrerface/icons/iconPe7"));
const IconRemix = React.lazy(() => import("../pages/ui-intrerface/icons/iconRemix"));
const IconTabler = React.lazy(() => import("../pages/ui-intrerface/icons/iconTabler"));
const IconTypicon = React.lazy(() => import("../pages/ui-intrerface/icons/iconTypicon"));
const IconWeather = React.lazy(() => import("../pages/ui-intrerface/icons/iconWeather"));
const DataTables = React.lazy(() => import("../pages/ui-intrerface/table/data-tables"));
const TablesBasic = React.lazy(() => import("../pages/ui-intrerface/table/tables-basic"));
const Widgets = React.lazy(() => import("../pages/ui-intrerface/widgets/widgets"));
const Patients = React.lazy(() => import("../pages/patients/patients"));
const Dashboard = React.lazy(() => import("../pages/dashboard/dashboard"));
const VideoCall = React.lazy(() => import("../pages/application/videoCall"));
const VoiceCall = React.lazy(() => import("../pages/application/voiceCall"));
const Chat = React.lazy(() => import("../pages/application/chat"));
const UiUtilities = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-utilities/uiUtilities"));
const UiClipboard = React.lazy(() => import("../pages/ui-intrerface/ui-advance/uiClipboard"));
const UiTooltips = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-tooltips/uiTooltips"));
const UiNavTabs = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-nav-tabs/uiNavTabs"));
const UiToasts = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-toasts/uiToasts"));
const UiTypography = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-typography/uiTypography"));
const ThemeTest = React.lazy(() => import("../components/theme-test/themeTest"));
const UiSpinner = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-spinner/uiSpinner"));
const UiScrollspy = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-scrollspy/uiScrollspy"));
const UiProgress = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-progress/uiProgress"));

const UiPlaceholders = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-placeholders/uiPlaceholders"));
const UiOffcanvas = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-offcanvas/uiOffcanvas"));
const UiPagination = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-pagination/uiPagination"));
const UiModals = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-modals/uiModals"));
const UiListGroup = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-list-group/uiListGroup"));
const UiLinks = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-links/uiLinks"));
const UiImages = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-images/uiImages"));
const UiGrid = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-grid/uiGrid"));
const UiRatio = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-ratio/uiRatio"));
const UiDropdowns = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-dropdowns/uiDropdowns"));
const UiCarousel = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-carousel/uiCarousel"));
const UiButtonsGroup = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-buttons-group/uiButtonsGroup"));
const UiCards = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-cards/uiCards"));
const UiButtons = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-buttons/uiButtons"));
const UiBreadcrumb = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-breadcrumb/uiBreadcrumb"));
const UiBadges = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-badges/uiBadges"));
const UiAvatar = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-avatar/uiAvatar"));
const UiAlerts = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-alerts/uiAlerts"));
const UiAccordion = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-accordion/uiAccordion"));
const Login = React.lazy(() => import("../pages/authentication/Login/login"));
const UiCollapse = React.lazy(() => import("../pages/ui-intrerface/base-ui/ui-collapse/uiCollapse"));
const UiDragula = React.lazy(() => import("../pages/ui-intrerface/ui-advance/dragula/dragula"));
const UiRangeslider = React.lazy(() => import("../pages/ui-intrerface/ui-advance/uiRangeslider"));
const UiRating = React.lazy(() => import("../pages/ui-intrerface/ui-advance/uiRating"));
const UiScrollbar = React.lazy(() => import("../pages/ui-intrerface/ui-advance/uiScrollbar"));
const UiLightbox = React.lazy(() => import("../pages/ui-intrerface/ui-advance/uiLightbox"));
const PatientSearch = React.lazy(() => import("../pages/patients/patientSearch"));
const PatientDetailsInsurance = React.lazy(() => import("../pages/patients/patientDetailsInsurance"));

/* Tenant */
const Tenant = React.lazy(() => import("../pages/Administration/Tenants/Tenant"));



/* ------------------------------ AssesmentPage ----------------------------- */
const SessionListPage = React.lazy(() => import("../pages/assesmentSession/SessionListPage"));
const AssesmentDashboard = React.lazy(() => import("../pages/assesmentSession/assesmentDashboard/AssesmentDashboard"));
const RegistrationFormBuilder = React.lazy(
	() => import("../pages/assesmentSession/RegistrationFormBuilder/RegistrationFormBuilder")
);
const PublicRegistrationForm = React.lazy(
	() => import("../pages/assesmentSession/publicRegistrationForm/PublicRegistrationForm")
);
const SessionRegistrations = React.lazy(
	() => import("../pages/assesmentSession/SessionRegistrations/SessionRegistrations")
);
const SessionAttendance = React.lazy(() => import("../pages/assesmentSession/Attendance/SessionAttendance"));
const AssesmentFormBuilder = React.lazy(() => import("../pages/assesmentSession/AssesmentCreate/AssesmentFormBuilder"));
const ReAssessment = React.lazy(() => import("../pages/assesmentSession/ReAssesment/ReAssessment"));
const FileManagement = React.lazy(() => import("../pages/assesmentSession/fileManagement/FileManagement"));
const AssessmentResults = React.lazy(() => import("../pages/assesmentSession/results/AssessmentResults"));
const PublicAssesmentTest = React.lazy(
	() => import("../pages/assesmentSession/PublicAssesmentTest/PublicAssesmentTest")
);



const route = all_routes;

const suspenseFallback = <div></div>;

export const publicRoutes = [
	{
		path: "/",
		name: "Root",
		element: <Navigate to={route.login1} />,
	},
	{
		id: "1",
		path: route.uiAccordion,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiAccordion />
			</Suspense>
		),

		meta_title: "Accordion",
	},
	{
		id: "2",
		path: route.addPatient,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AddPatient />
			</Suspense>
		),

		meta_title: "Add Patient",
	},
	{
		id: "3",
		path: route.uiAlerts,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiAlerts />
			</Suspense>
		),

		meta_title: "Alerts",
	},
	{
		id: "4",
		path: route.uiAvatar,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiAvatar />
			</Suspense>
		),

		meta_title: "Avatar",
	},
	{
		id: "5",
		path: route.uiBadges,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiBadges />
			</Suspense>
		),

		meta_title: "Badges",
	},
	{
		id: "6",
		path: route.uiBreadcrumb,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiBreadcrumb />
			</Suspense>
		),

		meta_title: "Breadcrumb",
	},
	{
		id: "7",
		path: route.uiButtons,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiButtons />
			</Suspense>
		),

		meta_title: "Buttons",
	},
	{
		id: "8",
		path: route.uiButtonsGroup,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiButtonsGroup />
			</Suspense>
		),

		meta_title: "Buttons Group",
	},
	{
		id: "9",
		path: route.uiCards,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiCards />
			</Suspense>
		),

		meta_title: "Cards",
	},
	{
		id: "10",
		path: route.uiCarousel,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiCarousel />
			</Suspense>
		),

		meta_title: "Carousel",
	},
	{
		id: "11",
		path: route.uiCollapse,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiCollapse />
			</Suspense>
		),

		meta_title: "Collapse",
	},
	{
		id: "12",
		path: route.uiDropdowns,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiDropdowns />
			</Suspense>
		),

		meta_title: "Dropdowns",
	},
	{
		id: "13",
		path: route.uiRatio,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiRatio />
			</Suspense>
		),

		meta_title: "Ratio",
	},
	{
		id: "14",
		path: route.uiGrid,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiGrid />
			</Suspense>
		),

		meta_title: "Grid",
	},
	{
		id: "15",
		path: route.uiImages,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiImages />
			</Suspense>
		),

		meta_title: "Images",
	},
	{
		id: "16",
		path: route.uiLinks,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiLinks />
			</Suspense>
		),

		meta_title: "Links",
	},
	{
		id: "17",
		path: route.uiListGroup,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiListGroup />
			</Suspense>
		),

		meta_title: "List Group",
	},
	{
		id: "18",
		path: route.uiModals,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiModals />
			</Suspense>
		),

		meta_title: "List Group",
	},
	{
		id: "19",
		path: route.uiOffcanvas,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiOffcanvas />
			</Suspense>
		),

		meta_title: "Offcanvas",
	},
	{
		id: "20",
		path: route.uiPagination,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiPagination />
			</Suspense>
		),

		meta_title: "Pagination",
	},
	{
		id: "21",
		path: route.uiPlaceholders,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiPlaceholders />
			</Suspense>
		),

		meta_title: "Placeholders",
	},
	{
		id: "22",
		path: route.manageInvoicesDetails,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ManageInvoicesDetails />
			</Suspense>
		),

		meta_title: "Invoices Details",
	},
	{
		id: "23",
		path: route.uiProgress,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiProgress />
			</Suspense>
		),

		meta_title: "Progress",
	},
	{
		id: "24",
		path: route.uiProgress,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiProgress />
			</Suspense>
		),

		meta_title: "Progress",
	},
	{
		id: "25",
		path: route.uiScrollspy,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiScrollspy />
			</Suspense>
		),

		meta_title: "Scrollspy",
	},
	{
		id: "26",
		path: route.uiSpinner,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiSpinner />
			</Suspense>
		),

		meta_title: "Spinner",
	},
	{
		id: "27",
		path: route.uiNavTabs,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiNavTabs />
			</Suspense>
		),

		meta_title: "Nav Tabs",
	},
	{
		id: "28",
		path: route.uiToasts,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiToasts />
			</Suspense>
		),

		meta_title: "Toasts",
	},
	{
		id: "29",
		path: route.uiTypography,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiTypography />
			</Suspense>
		),

		meta_title: "Typography",
	},
	{
		id: "30",
		path: route.uiTooltips,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiTooltips />
			</Suspense>
		),

		meta_title: "Tooltips",
	},
	{
		id: "31",
		path: route.uiUtilities,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiUtilities />
			</Suspense>
		),

		meta_title: "Utilities",
	},
	{
		id: "32",
		path: route.uiDragula,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiDragula />
			</Suspense>
		),

		meta_title: "Dragula",
	},
	{
		id: "33",
		path: route.uiClipboard,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiClipboard />
			</Suspense>
		),

		meta_title: "Clipboard",
	},
	{
		id: "34",
		path: route.uiRangeslider,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiRangeslider />
			</Suspense>
		),

		meta_title: "Range Slider",
	},
	{
		id: "35",
		path: route.uiRating,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiRating />
			</Suspense>
		),

		meta_title: "Rating",
	},
	{
		id: "36",
		path: route.uiScrollbar,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiScrollbar />
			</Suspense>
		),

		meta_title: "Scrollbar",
	},
	{
		id: "37",
		path: route.uiLightbox,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UiLightbox />
			</Suspense>
		),

		meta_title: "Lightbox",
	},
	{
		id: "38",
		path: route.chat,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Chat />
			</Suspense>
		),

		meta_title: "Chat",
	},
	{
		id: "39",
		path: route.voiceCall,
		element: (
			<Suspense fallback={suspenseFallback}>
				<VoiceCall />
			</Suspense>
		),

		meta_title: "Voice Call",
	},
	{
		id: "40",
		path: route.videoCall,
		element: (
			<Suspense fallback={suspenseFallback}>
				<VideoCall />
			</Suspense>
		),

		meta_title: "Video Call",
	},
	{
		id: "41",
		path: route.dashboard,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Dashboard />
			</Suspense>
		),

		meta_title: "Dashboard",
	},
	{
		id: "42",
		path: route.patients,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Patients />
			</Suspense>
		),

		meta_title: "Patients",
	},
	{
		id: "42",
		path: route.calendar,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Calendar />
			</Suspense>
		),

		meta_title: "Calendar",
	},
	{
		id: "43",
		path: route.email,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Email />
			</Suspense>
		),

		meta_title: "Email",
	},
	{
		id: "44",
		path: route.emailCompose,
		element: (
			<Suspense fallback={suspenseFallback}>
				<EmailCompose />
			</Suspense>
		),

		meta_title: "Email Compose",
	},
	{
		id: "45",
		path: route.emailDetails,
		element: (
			<Suspense fallback={suspenseFallback}>
				<EmailDetails />
			</Suspense>
		),

		meta_title: "Email Details",
	},
	{
		id: "46",
		path: route.contacts,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Contacts />
			</Suspense>
		),

		meta_title: "Contacts",
	},
	{
		id: "47",
		path: route.contactList,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ContactList />
			</Suspense>
		),

		meta_title: "Contacts List",
	},
	{
		id: "48",
		path: route.invoice,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Invoice />
			</Suspense>
		),

		meta_title: "Invoice",
	},
	{
		id: "49",
		path: route.addInvoice,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AddInvoice />
			</Suspense>
		),

		meta_title: "Add Invoice",
	},
	{
		id: "50",
		path: route.editInvoice,
		element: (
			<Suspense fallback={suspenseFallback}>
				<EditInvoice />
			</Suspense>
		),

		meta_title: "Edit Invoice",
	},
	{
		id: "51",
		path: route.invoiceDetails,
		element: (
			<Suspense fallback={suspenseFallback}>
				<InvoiceDetails />
			</Suspense>
		),

		meta_title: "Invoice Details",
	},
	{
		id: "52",
		path: route.todo,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Todo />
			</Suspense>
		),

		meta_title: "Todo",
	},
	{
		id: "53",
		path: route.notes,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Notes />
			</Suspense>
		),

		meta_title: "Notes",
	},
	{
		id: "54",
		path: route.kanbanView,
		element: (
			<Suspense fallback={suspenseFallback}>
				<KanbanView />
			</Suspense>
		),

		meta_title: "Notes",
	},
	{
		id: "55",
		path: route.fileManager,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FileManager />
			</Suspense>
		),

		meta_title: "File Manager",
	},
	{
		id: "56",
		path: route.socialFeed,
		element: (
			<Suspense fallback={suspenseFallback}>
				<SocialFeed />
			</Suspense>
		),

		meta_title: "Social Feed",
	},
	{
		id: "57",
		path: route.searchResult,
		element: (
			<Suspense fallback={suspenseFallback}>
				<SearchResult />
			</Suspense>
		),

		meta_title: "Search Result",
	},
	{
		id: "58",
		path: route.formBasicInputs,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormBasicInputs />
			</Suspense>
		),

		meta_title: "Form Elements",
	},
	{
		id: "59",
		path: route.formCheckboxRadios,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormCheckboxRadios />
			</Suspense>
		),

		meta_title: "Checks & Radios",
	},
	{
		id: "60",
		path: route.formFileupload,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FileUploadPage />
			</Suspense>
		),

		meta_title: "File Uploads",
	},
	{
		id: "",
		path: route.formGridGutters,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormGridGutters />
			</Suspense>
		),

		meta_title: "Grid & Gutters",
	},
	{
		id: "61",
		path: route.formInputGroups,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormInputGroups />
			</Suspense>
		),

		meta_title: "Form Input Groups",
	},
	{
		id: "62",
		path: route.formFloatingLabels,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormFloatingLabels />
			</Suspense>
		),

		meta_title: "Floating Label",
	},
	{
		id: "63",
		path: route.formHorizontal,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormHorizontal />
			</Suspense>
		),

		meta_title: "Form Horizontal",
	},
	{
		id: "64",
		path: route.formVertical,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormVertical />
			</Suspense>
		),

		meta_title: "Form Vertical",
	},
	{
		id: "65",
		path: route.formPickers,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormPickers />
			</Suspense>
		),

		meta_title: "Form Picker",
	},
	{
		id: "66",
		path: route.formSelect,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormSelect2 />
			</Suspense>
		),

		meta_title: "Form Select",
	},
	{
		id: "67",
		path: route.formValidation,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormValidation />
			</Suspense>
		),

		meta_title: "Form Validation",
	},
	{
		id: "68",
		path: route.formWizard,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormWizard />
			</Suspense>
		),

		meta_title: "Form Wizard",
	},
	{
		id: "69",
		path: route.formMask,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FormMask />
			</Suspense>
		),

		meta_title: "Form Mask",
	},
	{
		id: "70",
		path: route.chartApex,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ChartApex />
			</Suspense>
		),

		meta_title: "Apex Charts",
	},
	{
		id: "71",
		path: route.iconBootstrap,
		element: (
			<Suspense fallback={suspenseFallback}>
				<IconBootstrap />
			</Suspense>
		),

		meta_title: "Bootstrap Icons",
	},
	{
		id: "71",
		path: route.iconFlag,
		element: (
			<Suspense fallback={suspenseFallback}>
				<IconFlag />
			</Suspense>
		),

		meta_title: "Flag Icons",
	},
	{
		id: "72",
		path: route.iconFontawesome,
		element: (
			<Suspense fallback={suspenseFallback}>
				<IconFontawesome />
			</Suspense>
		),

		meta_title: "Fontawesome Icon",
	},
	{
		id: "73",
		path: route.iconIonic,
		element: (
			<Suspense fallback={suspenseFallback}>
				<IconIonic />
			</Suspense>
		),

		meta_title: "Ionic Icon",
	},
	{
		id: "74",
		path: route.iconMaterial,
		element: (
			<Suspense fallback={suspenseFallback}>
				<IconMaterial />
			</Suspense>
		),

		meta_title: "Material Icons",
	},
	{
		id: "75",
		path: route.iconPe7,
		element: (
			<Suspense fallback={suspenseFallback}>
				<IconPe7 />
			</Suspense>
		),

		meta_title: "Pe7 Icon",
	},
	{
		id: "76",
		path: route.iconRemix,
		element: (
			<Suspense fallback={suspenseFallback}>
				<IconRemix />
			</Suspense>
		),

		meta_title: "Remix Icons",
	},
	{
		id: "77",
		path: route.iconTabler,
		element: (
			<Suspense fallback={suspenseFallback}>
				<IconTabler />
			</Suspense>
		),

		meta_title: "Tabler Icons",
	},
	{
		id: "78",
		path: route.iconTypicon,
		element: (
			<Suspense fallback={suspenseFallback}>
				<IconTypicon />
			</Suspense>
		),

		meta_title: "Typicon Icon",
	},
	{
		id: "79",
		path: route.iconWeather,
		element: (
			<Suspense fallback={suspenseFallback}>
				<IconWeather />
			</Suspense>
		),

		meta_title: "Weather Icon",
	},
	{
		id: "80",
		path: route.dataTables,
		element: (
			<Suspense fallback={suspenseFallback}>
				<DataTables />
			</Suspense>
		),

		meta_title: "Data Table",
	},
	{
		id: "80",
		path: route.tablesBasic,
		element: (
			<Suspense fallback={suspenseFallback}>
				<TablesBasic />
			</Suspense>
		),

		meta_title: "Table Basic",
	},
	{
		id: "81",
		path: route.widgets,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Widgets />
			</Suspense>
		),

		meta_title: "Widgets",
	},
	{
		id: "82",
		path: route.allPatientsList,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AllPatientsList />
			</Suspense>
		),

		meta_title: "Patients",
	},
	{
		id: "83",
		path: route.addPatient,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AddPatient />
			</Suspense>
		),

		meta_title: "Add Patient",
	},
	{
		id: "84",
		path: route.editPatient,
		element: (
			<Suspense fallback={suspenseFallback}>
				<EditPatient />
			</Suspense>
		),

		meta_title: "Edit Patient",
	},
	{
		id: "85",
		path: route.patientDetails,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PatientDetails />
			</Suspense>
		),

		meta_title: "Patient Details",
	},
	{
		id: "86",
		path: route.patientDetailsAppointment,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PatientDetailsAppointments />
			</Suspense>
		),

		meta_title: "Patient Details Appointments",
	},
	{
		id: "87",
		path: route.patientDetailsVitalSign,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PatientDetailsVitalSigns />
			</Suspense>
		),

		meta_title: "Patient Details Vital Signs",
	},
	{
		id: "88",
		path: route.patientDetailsVisitHistory,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PatientDetailsVisitHistory />
			</Suspense>
		),

		meta_title: "Patient Details Visit History",
	},
	{
		id: "89",
		path: route.patientDetailsLabResults,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PatientDetailsLabResults />
			</Suspense>
		),

		meta_title: "Patient Details Lab Results",
	},
	{
		id: "90",
		path: route.patientdetailsPrescription,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PatientDetailsPrescription />
			</Suspense>
		),

		meta_title: "Patient Details Prescription",
	},
	{
		id: "91",
		path: route.patientetailsMedicalHistory,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PatientDetailsMedicalHistory />
			</Suspense>
		),

		meta_title: "Patient Details Medical History",
	},
	{
		id: "92",
		path: route.patientetailsDocuments,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PatientDetailsDocuments />
			</Suspense>
		),

		meta_title: "Patient Details Documents",
	},
	{
		id: "93",
		path: route.doctors,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Doctors />
			</Suspense>
		),

		meta_title: "Doctors",
	},
	{
		id: "94",
		path: route.allDoctorsList,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AllDoctorsList />
			</Suspense>
		),

		meta_title: "Doctors",
	},
	{
		id: "95",
		path: route.addDoctors,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AddDoctors />
			</Suspense>
		),

		meta_title: "Doctors",
	},
	{
		id: "96",
		path: route.editDoctors,
		element: (
			<Suspense fallback={suspenseFallback}>
				<EditDoctors />
			</Suspense>
		),

		meta_title: "Doctors",
	},
	{
		id: "97",
		path: route.doctorDetails,
		element: (
			<Suspense fallback={suspenseFallback}>
				<DoctorDetails />
			</Suspense>
		),

		meta_title: "Doctors - Details",
	},
	{
		id: "98",
		path: route.visits,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Visits />
			</Suspense>
		),

		meta_title: "Visits",
	},
	{
		id: "99",
		path: route.startVisits,
		element: (
			<Suspense fallback={suspenseFallback}>
				<StartVisits />
			</Suspense>
		),

		meta_title: "Start Visits",
	},
	{
		id: "100",
		path: route.labResults,
		element: (
			<Suspense fallback={suspenseFallback}>
				<LabResults />
			</Suspense>
		),

		meta_title: "Lab Results",
	},
	{
		id: "101",
		path: route.medicalResults,
		element: (
			<Suspense fallback={suspenseFallback}>
				<MedicalResults />
			</Suspense>
		),

		meta_title: "Medical Results",
	},
	{
		id: "102",
		path: route.pharmacy,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Pharmacy />
			</Suspense>
		),

		meta_title: "Pharmacy",
	},
	{
		id: "103",
		path: route.appointments,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Appointment />
			</Suspense>
		),

		meta_title: "Appointments",
	},
	{
		id: "104",
		path: route.staff,
		element: (
			<Suspense fallback={suspenseFallback}>
				<StaffLayout />
			</Suspense>
		),

		meta_title: "Staff List",
	},
	{
		id: "105",
		path: route.notifications,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Notifications />
			</Suspense>
		),

		meta_title: "Notifications",
	},
	{
		id: "106",
		path: route.messages,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Messages />
			</Suspense>
		),

		meta_title: "Messages",
	},
	{
		id: "106",
		path: route.manageInvoices,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ManageInvoices />
			</Suspense>
		),

		meta_title: "Invoices",
	},
	{
		id: "107",
		path: route.manageAddInvoices,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ManageAddInvoices />
			</Suspense>
		),

		meta_title: "Add Invoices",
	},
	{
		id: "108",
		path: route.manageEditInvoices,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ManageEditInvoices />
			</Suspense>
		),

		meta_title: "Edit Invoices",
	},
	{
		id: "109",
		path: route.generalSettings,
		element: (
			<Suspense fallback={suspenseFallback}>
				<GeneralSettings />
			</Suspense>
		),

		meta_title: "General-Settings",
	},
	{
		id: "110",
		path: route.securitySettings,
		element: (
			<Suspense fallback={suspenseFallback}>
				<SecuritySettings />
			</Suspense>
		),

		meta_title: "Security-Settings",
	},
	{
		id: "112",
		path: route.preferencesSettings,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PreferencesSettings />
			</Suspense>
		),

		meta_title: "Preferences-Settings",
	},
	{
		id: "113",
		path: route.appearanceSettings,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AppearanceSettings />
			</Suspense>
		),

		meta_title: "Appearance-Settings",
	},
	{
		id: "114",
		path: route.notificationsSettings,
		element: (
			<Suspense fallback={suspenseFallback}>
				<NotificationsSettings />
			</Suspense>
		),

		meta_title: "Notification-Settings",
	},

	{
		id: "117",
		path: route.plansBillingsSettings,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PlansBillingsSettings />
			</Suspense>
		),

		meta_title: "Plan & Billings-Settings",
	},
	{
		id: "118",
		path: route.appointmentConsultation,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AppointmentConsultation />
			</Suspense>
		),

		meta_title: "Appointments Consultation",
	},
	{
		id: "119",
		path: route.starterPage,
		element: (
			<Suspense fallback={suspenseFallback}>
				<StarterPage />
			</Suspense>
		),

		meta_title: "Starter Page",
	},
	{
		id: "120",
		path: route.privacyPolicy,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PrivacyPolicy />
			</Suspense>
		),

		meta_title: "Privacy Policy",
	},
	{
		id: "121",
		path: route.termsAndConditions,
		element: (
			<Suspense fallback={suspenseFallback}>
				<TermsAndConditions />
			</Suspense>
		),

		meta_title: "Terms and Conditions",
	},
	{
		id: "122",
		path: route.layoutMini,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Dashboard />
			</Suspense>
		),

		meta_title: "Dashboard",
	},
	{
		id: "123",
		path: route.layoutHoverview,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Dashboard />
			</Suspense>
		),

		meta_title: "Dashboard",
	},
	{
		id: "124",
		path: route.layoutHidden,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Dashboard />
			</Suspense>
		),

		meta_title: "Dashboard",
	},
	{
		id: "125",
		path: route.layoutFullwidth,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Dashboard />
			</Suspense>
		),

		meta_title: "Dashboard",
	},
	{
		id: "126",
		path: route.layoutRtl,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Dashboard />
			</Suspense>
		),

		meta_title: "Dashboard",
	},
	{
		id: "127",
		path: route.layoutDark,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Dashboard />
			</Suspense>
		),

		meta_title: "Dashboard",
	},
	{
		id: "128",
		path: route.requests,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Requests />
			</Suspense>
		),

		meta_title: "Requests",
	},
	{
		id: "129",
		path: route.appointmentCalendar,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AppointmentCalendar />
			</Suspense>
		),

		meta_title: "Appointments Calendar",
	},
	{
		id: "130",
		path: route.transactions,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Transactions />
			</Suspense>
		),

		meta_title: "Transaction",
	},
	{
		id: "131",
		path: route.transactionsDetails,
		element: (
			<Suspense fallback={suspenseFallback}>
				<TransactionDetails />
			</Suspense>
		),

		meta_title: "Transaction Details",
	},
	{
		id: "132",
		path: route.patientSearch,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PatientSearch />
			</Suspense>
		),

		meta_title: "Patient Search",
	},
	{
		id: "133",
		path: route.PatientDetailsInsurance,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PatientDetailsInsurance />
			</Suspense>
		),

		meta_title: "Patient Details Insurance",
	},
/* 	{
		id: "134",
		path: route.rfidReports,
		element: (
			<Suspense fallback={suspenseFallback}>
				<RfidReportsPage />
			</Suspense>
		),

		meta_title: "RFID Reports",
	}, */

	{
		id: "135",
		path: all_routes.employeeReport,
		element: (
			<Suspense fallback={suspenseFallback}>
				{import.meta.env.VITE_DYNAMIC_STAFF_REPORTS === "true" ? <RequireModuleAccess module={MODULE.REPORTS}><DynamicStaffReportPage mode="employee" /></RequireModuleAccess> : <EmployeeReportPage />}
			</Suspense>
		),

		meta_title: "Employee Report",
	},
	{
		id: "136",
		path: all_routes.summaryReport,
		element: (
			<Suspense fallback={suspenseFallback}>
				{import.meta.env.VITE_DYNAMIC_STAFF_REPORTS === "true" ? <RequireModuleAccess module={MODULE.REPORTS}><DynamicStaffReportPage mode="summary" /></RequireModuleAccess> : <SummaryReportPage />}
			</Suspense>
		),

		meta_title: "Summary Report",
	},
	{
		id: "137",
		path: all_routes.towerReport,
		element: (
			<Suspense fallback={suspenseFallback}>
				{import.meta.env.VITE_DYNAMIC_STAFF_REPORTS === "true" ? <RequireModuleAccess module={MODULE.REPORTS}><DynamicStaffReportPage mode="tower" /></RequireModuleAccess> : <TowerReportPage />}
			</Suspense>
		),

		meta_title: "Tower Report",
	},
	{
		id: "138",
		path: all_routes.timingReport,
		element: (
			<Suspense fallback={suspenseFallback}>
				<TimingReportPage />
			</Suspense>
		),

		meta_title: "Timing Report",
	},

	{
		id: "139",
		path: all_routes.nonPunchingReport,
		element: (
			<Suspense fallback={suspenseFallback}>
				<NonPunchingReportPage />
			</Suspense>
		),

		meta_title: "Non-Punching Report",
	},
	{
		id: "night-report",
		path: all_routes.nightReport,
		element: (
			<RequireModuleAccess module={MODULE.REPORTS}>
				<Suspense fallback={suspenseFallback}>
					<NightReportScopedPage />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Night Report",
	},
	{
		id: "designation-room-report",
		path: all_routes.designationRoomReport,
		element: (
			<RequireModuleAccess module={MODULE.REPORTS}>
				<Suspense fallback={suspenseFallback}>
					<DesignationRoomScopedPage />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Designation Room Report",
	},
	{
		id: "140",
		path: all_routes.offlineDeviceReport,
		element: (
			<RequireModuleAccess module={MODULE.REPORTS}>
				<Suspense fallback={suspenseFallback}>
					<OfflineRoomReportPage />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Offline Room Report",
	},

	{
		id: "141", 
		path: all_routes.activeUnitsReport, 
		element: (
			<RequireModuleAccess module={MODULE.REPORTS} masterAdminOnly>
				<Suspense fallback={suspenseFallback}>
					<ActiveUnitsPage />
				</Suspense>
			</RequireModuleAccess>
		),

		meta_title: "Active Units Report", 
	},
	{
		id: "report-location-config",
		path: all_routes.reportLocationConfig,
		element: (
			<RequireModuleAccess module={MODULE.REPORTS}>
				<Suspense fallback={suspenseFallback}>
					<ReportLocationConfigPage />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "RFID Location Configuration",
	},

	{
		id: "142",
		path: all_routes.roomReport, 
		element: (
			<Suspense fallback={suspenseFallback}>
				<RoomReportPage />
			</Suspense>
		),

		meta_title: "Room Report",
	},
	{
		id: "143",
		path: all_routes.staffFoodReport,
		element: (
			<Suspense fallback={suspenseFallback}>
				<StaffFoodPage />
			</Suspense>
		),

		meta_title: "Staff Food Report",
	},

	{
		id: 149,
		path: all_routes.emailRecipients,
		element: (
			<Suspense fallback={<div>Loading...</div>}>
				<EmailRecipientsPage />
			</Suspense>
		),

		meta_title: "Email Recipients",
	},

	/* --------------------------  Tenants - Rajesh ---------------------------- */
	{
		id: "150",
		path: route.tenant,
		element: (
			<RequireModuleAccess module={MODULE.ADMINISTRATION}>
				<Suspense fallback={suspenseFallback}>
					<Tenant />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Administaration-Tenants",
	},
	{
		id: "151",
		path: route.hierarchyOverview,
		element: (
			<RequireModuleAccess module={MODULE.ADMINISTRATION}>
				<Suspense fallback={suspenseFallback}>
					<HierarchyOverview />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Administration-Hierarchy Overview",
	},
	{
		id: "152",
		path: route.regionManagement,
		element: (
			<RequireModuleAccess module={MODULE.ADMINISTRATION}>
				<Suspense fallback={suspenseFallback}>
					<RegionManagement />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Administration-Regions",
	},
	{
		id: "153",
		path: route.companyManagement,
		element: (
			<RequireModuleAccess module={MODULE.ADMINISTRATION}>
				<Suspense fallback={suspenseFallback}>
					<CompanyManagement />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Administration-Companies",
	},
	{
		id: "154",
		path: route.branchManagement,
		element: (
			<RequireModuleAccess module={MODULE.ADMINISTRATION}>
				<Suspense fallback={suspenseFallback}>
					<BranchManagement />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Administration-Branches",
	},
	{
		id: "155",
		path: route.moduleManagement,
		element: (
			<RequireModuleAccess module={MODULE.ADMINISTRATION}>
				<Suspense fallback={suspenseFallback}>
					<ModuleManagement />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Administration-Modules",
	},
	{
		id: "156",
		path: route.rolesAndPermissions,
		element: (
			<RequireModuleAccess module={MODULE.ADMINISTRATION}>
				<Suspense fallback={suspenseFallback}>
					<RolesAndPermissions />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Administration-Roles & Permissions",
	},
	{
		id: "157",
		path: route.userManagement,
		element: (
			<RequireModuleAccess module={MODULE.ADMINISTRATION}>
				<Suspense fallback={suspenseFallback}>
					<UserManagement />
				</Suspense>
			</RequireModuleAccess>
		),
		meta_title: "Administration-Users",
	},



	/* ----------------------------- FormbuilderPage ---------------------------- */

	{
		id: "160",
		path: route.assesmentDashboard,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AssesmentDashboard />
			</Suspense>
		),
		meta_title: "Assessment Sessions",
	},
	{
		id: "161",
		path: route.assessmentSessions,
		element: (
			<Suspense fallback={suspenseFallback}>
				<SessionListPage />
			</Suspense>
		),
		meta_title: "Assessment Sessions",
	},
	{
		id: "162",
		path: route.registrationFormBuilder,
		element: (
			<Suspense fallback={suspenseFallback}>
				<RegistrationFormBuilder />
			</Suspense>
		),
		meta_title: "Registration Form Builder",
	},
	{
		id: "163",
		path: route.sessionRegistrations,
		element: (
			<Suspense fallback={suspenseFallback}>
				<SessionRegistrations />
			</Suspense>
		),
		meta_title: "Session Registrations",
	},
	{
		id: "164",
		path: route.sessionAttendance,
		element: (
			<Suspense fallback={suspenseFallback}>
				<SessionAttendance />
			</Suspense>
		),
		meta_title: "Session Attendance",
	},
	{
		id: "165",
		path: route.assessmentFormBuilder,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AssesmentFormBuilder />
			</Suspense>
		),
		meta_title: "Session Attendance",
	},
	{
		id: "166",
		path: route.assessmentReassess,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ReAssessment />
			</Suspense>
		),
		meta_title: "Re-Assessment",
	},
	{
		id: "167",
		path: route.fileManagement,
		element: (
			<Suspense fallback={suspenseFallback}>
				<FileManagement />
			</Suspense>
		),
		meta_title: "File Management",
	},
	{
		id: "168",
		path: route.assessmentResults,
		element: (
			<Suspense fallback={suspenseFallback}>
				<AssessmentResults />
			</Suspense>
		),
		meta_title: "Assessment Results",
	},

];

/* ----------------- AuthRoutes ------------------------ */

export const authRoutes = [
	{
		id: "1",
		path: route.login,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Login />
			</Suspense>
		),

		meta_title: "Sign In",
	},
	{
		id: "2",
		path: route.signUp,
		element: (
			<Suspense fallback={suspenseFallback}>
				<SignUp />
			</Suspense>
		),

		meta_title: "Sign UP",
	},
	{
		id: "3",
		path: route.forgotPassword,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ForgotPassword />
			</Suspense>
		),

		meta_title: "Forgot Password",
	},
	{
		id: "4",
		path: route.changePassword,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ChangePassword />
			</Suspense>
		),

		meta_title: "Change Password",
	},
	{
		id: "5",
		path: route.lockScreen,
		element: (
			<Suspense fallback={suspenseFallback}>
				<LockScreen />
			</Suspense>
		),

		meta_title: "Lock Screen",
	},
	{
		id: "6",
		path: route.error404,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Error404 />
			</Suspense>
		),

		meta_title: "Error 404",
	},
	{
		id: "7",
		path: route.error500,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Error500 />
			</Suspense>
		),

		meta_title: "Error 500",
	},
	{
		id: "8",
		path: route.comingSoon,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ComingSoon />
			</Suspense>
		),

		meta_title: "Coming Soon",
	},
	{
		id: "9",
		path: route.underMaintenance,
		element: (
			<Suspense fallback={suspenseFallback}>
				<UnderMaintenance />
			</Suspense>
		),

		meta_title: "Under Maintenance",
	},
	{
		id: "10",
		path: route.themeTest,
		element: (
			<Suspense fallback={suspenseFallback}>
				<ThemeTest />
			</Suspense>
		),

		meta_title: "Theme Test",
	},
	{
		id: "11",
		path: route.error401,
		element: (
			<Suspense fallback={suspenseFallback}>
				<Error401 />
			</Suspense>
		),

		meta_title: "Error 401",
	},
	{
		id: "12",
		path: route.publicRegistrationForm,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PublicRegistrationForm />
			</Suspense>
		),

		meta_title: "Error 401",
	},
	{
		id: "13",
		path: route.publicAssessment,
		element: (
			<Suspense fallback={suspenseFallback}>
				<PublicAssesmentTest />
			</Suspense>
		),

		meta_title: "Assessment Test",
	},
];
