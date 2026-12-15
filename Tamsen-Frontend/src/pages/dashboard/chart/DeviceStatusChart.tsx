import Chart from "react-apexcharts";

interface DeviceStatusChartProps {
	onlineDevices: number;
	offlineDevices: number;
	maintenanceDevices: number;
	theme: string;
}

const DeviceStatusChart = ({ onlineDevices, offlineDevices, maintenanceDevices, theme }: DeviceStatusChartProps) => {
	const totalDevices = onlineDevices + offlineDevices + maintenanceDevices;

	if (totalDevices === 0) {
		return (
			<div className="text-center py-4 text-muted">
			<i className="ti ti-database-off fs-4"></i>
				<div className="mt-2">No Device Data</div>
			</div>
		);
	}
	return (
		<div className="d-flex justify-content-center mt-2 bg-body-secondary text-dark">
			<Chart
				type="donut"
				width={120}
				height={120}
				key={`${theme}-${onlineDevices}-${offlineDevices}-${maintenanceDevices}`}
				series={[onlineDevices, offlineDevices, maintenanceDevices]}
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
					labels: ["Online", "Offline", "Maintenance"],
					legend: {
						show: false,
					},
					dataLabels: {
						enabled: false,
					},
					stroke: {
						width: 1,
					},
					colors: ["#10B981", "#EF4444", "#F59E0B"],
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
										formatter: () => String(onlineDevices + offlineDevices + maintenanceDevices),
									},
								},
							},
						},
					},
				}}
			/>
		</div>
	);
};

export default DeviceStatusChart;
