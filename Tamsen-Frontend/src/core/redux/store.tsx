import { configureStore } from "@reduxjs/toolkit";
import authReducer from "./AuthState/AuthSlice";
import sidebarSlice from "./sidebarSlice";
import themeReducer from "./themeSlice";

const store = configureStore({
	reducer: {
		sidebarSlice: sidebarSlice,
		theme: themeReducer,
		auth: authReducer,
	},
});

// Types for RootState and AppDispatch
export type RootState = ReturnType<typeof store.getState>;
export type AppDispatch = typeof store.dispatch;

// Typed hooks for useDispatch and useSelector
import type { TypedUseSelectorHook } from "react-redux";
import { useDispatch, useSelector } from "react-redux";
export const useAppDispatch = () => useDispatch<AppDispatch>();
export const useAppSelector: TypedUseSelectorHook<RootState> = useSelector;

export default store;
