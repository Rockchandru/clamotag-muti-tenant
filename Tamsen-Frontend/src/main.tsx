// import { StrictMode } from "react";
import { useEffect } from "react";
import { createRoot } from "react-dom/client";
import { Provider } from "react-redux";
import { BrowserRouter, useLocation } from "react-router-dom";
import ErrorBoundary from "./components/common-error-boundary/ErrorBoundary";
import store from "./core/redux/store.js";
import { base_path } from "./environment.js";
import "./i18n";
import DynamicTitle from "./routes/dynamicTitle";
import ALLRoutes from "./routes/router.js";
/* React Query */
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ReactQueryDevtools } from "@tanstack/react-query-devtools";

// Essential CSS imports only
import "@fortawesome/fontawesome-free/css/all.min.css";
import "@tabler/icons-webfont/dist/tabler-icons.css";
import "bootstrap/dist/css/bootstrap.min.css";

import "../src/assets/scss/custom.scss";

//rc-slider
import "rc-slider/assets/index.css";

// Initialize Bootstrap globally
// eslint-disable-next-line @typescript-eslint/ban-ts-comment
// @ts-expect-error
import * as bootstrap from "bootstrap/dist/js/bootstrap.bundle.min.js";
import { Bounce, ToastContainer } from "react-toastify";
(window as any).bootstrap = bootstrap;

// eslint-disable-next-line react-refresh/only-export-components
function GlobalTooltipInit() {
	const location = useLocation();
	useEffect(() => {
		if ((window as any).bootstrap) {
			// Clean up any existing tooltips
			const oldTooltips = document.querySelectorAll(".tooltip");
			oldTooltips.forEach((el) => el.parentNode && el.parentNode.removeChild(el));
			// Initialize new tooltips
			const tooltipTriggerList = [].slice.call(document.querySelectorAll('[data-bs-toggle="tooltip"]'));
			tooltipTriggerList.forEach(function (tooltipTriggerEl) {
				new (window as any).bootstrap.Tooltip(tooltipTriggerEl);
			});
		}
	}, [location]);
	return null;
}

/* React Query - Rajesh */
const queryClient = new QueryClient({
	defaultOptions: {
		queries: {
			staleTime: 10 * 60 * 1000, // 5 mins
			refetchOnWindowFocus: false,
			refetchOnReconnect: false,
			retry: 3,
		},
	},
});

/* Theme -Rajesh */
const themeSettings = localStorage.getItem("themeSettings");

const theme = themeSettings ? JSON.parse(themeSettings)["data-bs-theme"] : "light";

createRoot(document.getElementById("root")!).render(
	// <StrictMode>
	<Provider store={store}>
		<QueryClientProvider client={queryClient}>
			<BrowserRouter basename={base_path}>
				<GlobalTooltipInit />
				<ErrorBoundary>
					<ALLRoutes />
					<DynamicTitle />
				</ErrorBoundary>
				<ToastContainer
					position="top-right"
					autoClose={3000}
					hideProgressBar={false}
					newestOnTop
					closeOnClick
					pauseOnHover
					draggable
					limit={3}
					theme={theme}
					transition={Bounce}
				/>
			</BrowserRouter>
			{import.meta.env.DEV && <ReactQueryDevtools initialIsOpen={false} />}
		</QueryClientProvider>
	</Provider>
	// </StrictMode>
);
