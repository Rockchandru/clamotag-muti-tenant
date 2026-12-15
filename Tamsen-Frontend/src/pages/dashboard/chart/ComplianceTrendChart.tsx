import type { ApexOptions } from "apexcharts";
import { useEffect, useMemo, useState } from "react";
import Chart from "react-apexcharts";
import { useSelector } from "react-redux";
import api from "../../../api";
import { Flex, Spin } from "antd";

const ComplianceTrendChart = ({ clientCode }: { clientCode: string | null }) => {
	const [graphData, setGraphData] = useState<any[]>([]);
	const [loading, setLoading] = useState(true);
	//theme
	const theme = useSelector((state: any) => {
		return state.theme.themeSettings["data-bs-theme"];
	});

	useEffect(() => {
		let cancelled = false;
		setGraphData([]);
		setLoading(true);
		const fetchData = async () => {
			try {
				const res = await api.get("/punch-trends");
				if (!cancelled) setGraphData(res.data?.data?.complianceTrend || []);
			} catch {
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

	// Categories

	const categories = useMemo(() => {
		return graphData.map((item) => {
			const date = new Date(item.date);

			if (isNaN(date.getTime())) return "Invalid";

			return date.toLocaleDateString("en-GB", {
				day: "2-digit",
				month: "short",
			});
		});
	}, [graphData]);

	// Datas
	const data = useMemo(() => {
		return graphData.map((item) => Number(Number(item.value ?? 0).toFixed(2)));
	}, [graphData]);

	const series = useMemo(
		() => [
			{
				name: "Compliance",
				data,
			},
		],
		[data]
	);

	const options: ApexOptions = {
		chart: {
			type: "line",
			height: 300,

			toolbar: { show: false },
			zoom: { enabled: false },
		},

		stroke: {
			curve: "straight",
			width: 3,
		},
		colors: ["#FF3B30"], // red line
		markers: {
			size: 5,
		},
		dataLabels: {
			enabled: true,
			style: { colors: ["#FF3B30"] },
			formatter: (val: number) => `${val.toFixed(0)}%`,
			offsetY: -10,
		},
		xaxis: {
			categories: categories,
		},
		yaxis: {
			labels: {
				formatter: (val: number) => `${val.toFixed(0)}%`,
			},
		},
		grid: {
			borderColor: "#eee",
		},
		title: {
			text: "Compliance Trend (Last 7 Days)",
			align: "left",
			style: { fontWeight: "600", fontSize: "15px" },
		},
		tooltip: {
			marker: { show: false },
		},
	};
	if (loading) {
		return (
			<Flex
				vertical
				align="center"
				justify="center"
				gap={20}
				style={{
					minHeight: "250px",
				}}
			>
				<Spin size="large" />

				<div >Compliance Trend Chart Loading...</div>
			</Flex>
		);
	}
	return <Chart options={options} series={series} key={`${theme}-${graphData.length}`} type="line" height={350} />;
};

export default ComplianceTrendChart;
