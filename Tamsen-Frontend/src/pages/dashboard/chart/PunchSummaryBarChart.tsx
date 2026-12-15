import Chart from "react-apexcharts";

interface PunchSummaryBarChartProps {
	totalCheckIns: number;
	totalCheckOuts: number;
	totalLateEntries: number;
	theme: string;
}

const PunchSummaryBarChart = ({
	totalCheckIns,
	totalCheckOuts,
	totalLateEntries,
	theme,
}: PunchSummaryBarChartProps) => {
	const totalPunches = totalCheckIns + totalCheckOuts + totalLateEntries;

	if (totalPunches === 0) {
		return (
			<div className="d-flex flex-column align-items-center justify-content-center text-muted">
				<i className="ti ti-fingerprint-off" style={{ fontSize: 32 }} />
				<span className="mt-2">No Punch Data</span>
			</div>
		);
	}

	return (
		<Chart
			key={`${theme}-${totalCheckIns}-${totalCheckOuts}-${totalLateEntries}`}
			type="bar"
			height={150}

			series={[
				{
					name: "Punches",
					data: [totalCheckIns, totalCheckOuts, totalLateEntries],
				},
			]}
			options={{
				theme: {
					mode: "light",
				},

				chart: {
					offsetY:-30,
					parentHeightOffset:0,
					background: "transparent",
					toolbar: {
						show: false,
					},
				},

				xaxis: {
					categories: ["Check In", "Check Out", "Late Entry"],
					labels: {
						show: false,
					},
					axisBorder: {
						show: true,
					},
					axisTicks: {
						show: true,
					},
				},

				yaxis: {
					labels: {
						show: false,
					},
				},

				legend: {
					show: false,
					position: "bottom",
					fontSize: "11px",
				},

				dataLabels: {
					enabled: false,
				},

				grid: {
					show: false,
				},

				plotOptions: {
					bar: {
						distributed: true,
						borderRadius: 3,
						borderRadiusApplication: "end",
						columnWidth: "45%",
					},
				},
				colors: ["#22c55e", "#3b82f6", "#f59e0b"],

				tooltip: {
					marker: { show: false },
					y: {
						formatter: (value: number) => value.toString(),
					},
				},
			}}
		/>
	);
};

export default PunchSummaryBarChart;
