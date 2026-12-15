import { Link } from "react-router-dom";

const CommonFooter = () => {
  return (
    <footer className="footer text-center" role="contentinfo">
      <p className="mb-0 text-dark">
        2026 ©
        <Link
          to="https://www.tamsen.in"
          className="link-primary ms-1"
          aria-label="TamSen"
        >
          Tamsen 
        </Link>{" "}
        - All Rights Reserved.
      </p>
    </footer>
  );
};

export default CommonFooter;
