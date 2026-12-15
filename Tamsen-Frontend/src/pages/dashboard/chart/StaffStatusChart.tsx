import Chart from "react-apexcharts";

interface StaffStatusChartProps {
	presentStaff: number;
	absentStaff: number;
	onLeaveStaff: number;
	theme: string;
}

const StaffStatusChart = ({ presentStaff, absentStaff, onLeaveStaff, theme }: StaffStatusChartProps) => {
	const totalStaff = presentStaff + absentStaff + onLeaveStaff;

	if (totalStaff === 0) {
		return (
			<div className="d-flex flex-column align-items-center justify-content-center text-muted" style={{ height: 120 }}>
				<i className="ti ti-user-off" style={{ fontSize: 32 }} />
				<span className="mt-2">No Staff Data</span>
			</div>
		);
	}

	return (
		<div className="d-flex justify-content-center mt-2">
			<Chart
				type="donut"
				width={120}
				height={120}
				key={`${theme}-${presentStaff}-${absentStaff}-${onLeaveStaff}`}
				series={[presentStaff, absentStaff, onLeaveStaff]}
				options={{
					theme: {
						mode: theme === "dark" ? "dark" : "light",
					},

					chart: {
						background: "transparent",
						toolbar: {
							show: false,
						},
					},

					labels: ["Present", "Absent", "On Leave"],

					legend: {
						show: false,
					},

					dataLabels: {
						enabled: false,
					},

					stroke: {
						width: 1,
					},

					colors: [
						"#10B981", // Present
						"#EF4444", // Absent
						"#F59E0B", // Leave
					],

					plotOptions: {
						pie: {
							donut: {
								size: "60%",

								labels: {
									show: true,

									name: {
										show: true,
										fontSize: "10px",
										offsetY: 1,
									},

									value: {
										show: true,
										fontSize: "10px",
										fontWeight: 600,
										offsetY: 1,
									},

									total: {
										show: true,
										label: "Total",
										fontSize: "10px",

										formatter: () => String(presentStaff + absentStaff + onLeaveStaff),
									},
								},
							},
						},
					},

					tooltip: {
						y: {
							formatter: (value: number) => `${value}`,
						},
					},
				}}
			/>
		</div>
	);
};

export default StaffStatusChart;
