import type { ApexOptions } from "apexcharts";
import { useEffect, useState } from "react";
import Chart from "react-apexcharts";

import { useSelector } from "react-redux";
import api from "../../../api";
import { Flex, Spin } from "antd";

const HourlyPunchTrend = ({ clientCode }: { clientCode: string | null }) => {
	const [hourlyTrend, setHourlyTrend] = useState([]);
		const [loading, setLoading] = useState(false);

	const totalPunch = hourlyTrend.reduce((acc, val) => acc + val, 0);
	// theme
	const theme = useSelector((state: any) => {
		return state.theme.themeSettings["data-bs-theme"];
	});

	useEffect(() => {
		let cancelled = false;
		setHourlyTrend([]);
		setLoading(true);
		const fetchData = async () => {
			try {
				const res = await api.get("/punch-trends");
				if (!cancelled) setHourlyTrend(res?.data?.data?.hourlyTrend || []);
			} catch  {
				// 
			} finally {
				if (!cancelled) setLoading(false);
			}
		};

		fetchData();
		return () => {
			cancelled = true;
		};
	}, [clientCode]);

	const options: ApexOptions = {
		chart: {
			type: "area",
			toolbar: { show: false },
			zoom: {
				enabled: false,
			},
		},

		dataLabels: {
			enabled: false,
		},
		stroke: {
			curve: "smooth",
		},
		title: {
			text: "Hourly Punch Trend",
			align: "left",
			style: { fontWeight: "600", fontSize: "15px" },
		},
		subtitle: {
			text: `Total Punch Count : ${totalPunch}`,
			align: "right",
			offsetY: 1,
			offsetX: -10,
			style: {
				fontSize: "14px",
			},
		},
		xaxis: {
			categories: [
				"12AM",
				"1AM",
				"2AM",
				"3AM",
				"4AM",
				"5AM",
				"6AM",
				"7AM",
				"8AM",
				"9AM",
				"10AM",
				"11AM",
				"12PM",
				"1PM",
				"2PM",
				"3PM",
				"4PM",
				"5PM",
				"6PM",
				"7PM",
				"8PM",
				"9PM",
				"10PM",
				"11PM",
			],
			tickAmount: 7,
			tickPlacement: "on",
		},
		yaxis: {
			opposite: false,
		},
		legend: {
			horizontalAlign: "left",
		},
	};

	const series = [
		{
			name: "Punch Count",
			data: hourlyTrend,
		},
	];

if (loading) {
  return (
    <Flex
      vertical
      align="center"
      justify="center"
      gap={20}
      style={{
		  minHeight: 250,
      }}
    >
      <Spin size="large" />

      <div>
         Hourly Punch Trend Loading... 
      </div>
    </Flex>
  );
}

	return <div className="hourly-chart"><Chart options={options} key={theme} series={series} type="area" height={350} /></div>;
};

export default HourlyPunchTrend;
