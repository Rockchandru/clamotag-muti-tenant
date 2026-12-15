export const formatNumberIndian = (value: number): string => {
	return new Intl.NumberFormat("en-IN").format(value);
};
