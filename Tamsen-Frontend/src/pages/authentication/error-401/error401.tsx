import { Link } from "react-router-dom";
import ImageWithBasePath from "../../../components/image-with-base-path";
import { all_routes } from "../../../routes/all_routes";

import error401 from "../../../assets/img/error/error-401.png";
const Error401 = () => {
	return (
		<>
			{/* Start Content */}
			<div className="container-fuild">
				<div className="w-100 overflow-hidden position-relative flex-wrap d-block vh-100 z-1">
					<div className="row justify-content-center align-items-center vh-100 overflow-auto flex-wrap ">
						<div className="col-lg-6">
							<div className="d-flex flex-column align-items-center justify-content-center p-3">
								<div className="error-images mb-4 w-75">
									<ImageWithBasePath src={error401} alt="error" className="img-fluid" />
								</div>
								<div className="text-center">
									<h4 className="mb-2">401 - Unauthorized Access</h4>

									<p className="text-center text-muted">
										You do not have permission to access this page.
										<br />
										Please contact your administrator or sign in with an authorized account.
									</p>

									<div className="d-flex justify-content-center">
										<Link to={all_routes.dashboard} className="btn btn-primary d-flex align-items-center">
											Back to Dashboard
										</Link>
									</div>
								</div>
							</div>
						</div>
					</div>
				</div>
			</div>
			{/* End Content */}
		</>
	);
};
export default Error401;
