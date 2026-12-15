import { createSlice, type PayloadAction } from "@reduxjs/toolkit";
import type { LoginResponse } from "../../../pages/authentication/Login/loginTypes";
import { clearAuthStorage, getStoredAuth, persistAuth } from "../../auth/authStorage";

interface AuthState {
	user: LoginResponse | null;
}

const initialState: AuthState = {
	user: getStoredAuth(),
};

const authSlice = createSlice({
	name: "auth",
	initialState,

	reducers: {
		setAuth(state, action: PayloadAction<LoginResponse>) {
			state.user = action.payload;

			persistAuth(action.payload);
		},

		clearAuth(state) {
			state.user = null;

			clearAuthStorage();
		},
	},
});

export const { setAuth, clearAuth } = authSlice.actions;

export default authSlice.reducer;
